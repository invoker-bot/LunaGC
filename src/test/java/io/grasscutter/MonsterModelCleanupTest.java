package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.binout.config.ConfigEntityMonster;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Ordinary monster death keeps its animation, then removes any client-side corpse left behind. */
class MonsterModelCleanupTest {
    private AbilityTestFixture fixture;
    private ConfigEntityMonster hilichurl;

    @BeforeAll
    static void initialize() { Grasscutter.getConfig(); }

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        fixture.scene.getWorld().getScenes().put(fixture.scene.getId(), fixture.scene);
        hilichurl = new Gson().fromJson(Files.readString(Path.of(
                "resources/BinOutput/Monster/ConfigMonster_Hili_None_01.json")), ConfigEntityMonster.class);
        assertEquals(4, hilichurl.getCombat().getDie().getDieForceDisappearTime());
    }

    @AfterEach
    void close() { fixture.close(); }

    private final class Monster extends EntityMonster {
        private final ConfigEntityMonster config;
        private int deaths;

        Monster(int id, ConfigEntityMonster config) {
            this(id, config, "MONSTER_ORDINARY");
        }

        Monster(int id, ConfigEntityMonster config, String type) {
            super(fixture.scene, new Gson().fromJson(
                    "{id:21010201,type:'" + type + "',equips:[],affix:[],hpDrops:[]}",
                    MonsterData.class), new Position(), new Position(), 5);
            this.config = config;
            setId(id);
            setGroupId(133003204);
            setConfigId(819);
            setFightProperty(FightProperty.FIGHT_PROP_MAX_HP, 100);
            setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 100);
        }

        @Override public ConfigEntityMonster getConfigEntityMonster() { return config; }
        @Override public void initAbilities() {}
        @Override public void recalcStats() {}
        @Override public void onDeath(int attackerId) { deaths++; }
    }

    private Monster monster(int id) {
        var monster = new Monster(id, hilichurl);
        fixture.scene.addEntity(monster);
        return monster;
    }

    private void kill(Monster monster) {
        monster.damage(100, 0, ElementType.None);
        assertNull(fixture.scene.getEntityById(monster.getId()));
        assertEquals(1, monster.deaths);
    }

    private List<SceneEntityDisappearNotify> disappearances() {
        return fixture.scene.packets.stream()
                .filter(packet -> packet.getOpcode() == PacketOpcodes.SceneEntityDisappearNotify)
                .map(packet -> {
                    try { return SceneEntityDisappearNotify.parseFrom(packet.getData()); }
                    catch (Exception failure) { throw new AssertionError(failure); }
                }).toList();
    }

    private void advance(double seconds) {
        int ticks = (int) Math.ceil(seconds * 1000 /
                emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs);
        for (int i = 0; i < ticks; i++) fixture.scene.getScheduler().runTasks();
    }

    @Test
    void originalHilichurlForceDisappearTimeClearsStuckDeathModelWithoutAnotherKill() {
        var monster = monster(4198001);
        kill(monster);
        assertEquals(1, fixture.scene.getKilledMonsterCount());
        assertEquals(List.of(VisionType.VisionType_VISION_DIE),
                disappearances().stream().map(SceneEntityDisappearNotify::getDisappearType).toList());
        advance(3);
        assertEquals(1, disappearances().size(), "allow the configured death animation to finish");
        advance(1);
        assertEquals(2, disappearances().size(), "a stuck client death model needs a final removal");
        var removal = disappearances().get(1);
        assertEquals(VisionType.VisionType_VISION_REMOVE, removal.getDisappearType());
        assertEquals(List.of(monster.getId()), removal.getEntityListList());
        advance(10);
        assertEquals(2, disappearances().size());
        assertEquals(1, monster.deaths);
        assertEquals(1, fixture.scene.getKilledMonsterCount());
    }

    @Test
    void repeatedLethalHitsDoNotDuplicateCleanupOrDeathSettlement() {
        var monster = monster(4198002);
        kill(monster);
        fixture.scene.killEntity(monster);
        monster.damage(100, 0, ElementType.None);
        advance(4);
        assertEquals(2, disappearances().size());
        assertEquals(1, monster.deaths);
        assertEquals(1, fixture.scene.getKilledMonsterCount());
    }

    @Test
    void cleanupCannotRemoveALivingReplacementWithTheSameEntityId() {
        var old = monster(4198003);
        kill(old);
        var replacement = monster(old.getId());
        fixture.scene.packets.clear();
        advance(5);
        assertTrue(disappearances().isEmpty());
        assertSame(replacement, fixture.scene.getEntityById(old.getId()));
        assertEquals(100, replacement.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP));
    }

    @Test
    void replacementThenUnloadCancelsEvenAnAlreadyFetchedOldCleanup() {
        var old = monster(4198004);
        kill(old);
        var pending = fixture.scene.getScheduler().getTask(0);
        assertNotNull(pending, "death must register a cleanup deadline");
        var replacement = monster(old.getId());
        fixture.scene.removeEntity(replacement, VisionType.VisionType_VISION_MISS);
        fixture.scene.packets.clear();
        pending.run();
        advance(5);
        assertTrue(disappearances().isEmpty(), "the old corpse no longer owns this entity ID");
    }

    @Test
    void replacementDeathKeepsItsOwnDeadline() {
        var old = monster(4198005);
        kill(old);
        advance(3);
        var replacement = monster(old.getId());
        kill(replacement);
        fixture.scene.packets.clear();
        advance(1);
        assertTrue(disappearances().isEmpty());
        advance(3);
        assertEquals(1, disappearances().size());
        assertEquals(VisionType.VisionType_VISION_REMOVE, disappearances().get(0).getDisappearType());
        assertEquals(2, fixture.scene.getKilledMonsterCount());
    }

    @Test
    void retiredSceneCannotSendCleanupIntoANewSceneInstance() {
        kill(monster(4198006));
        fixture.scene.getWorld().getScenes().remove(fixture.scene.getId());
        fixture.scene.packets.clear();
        advance(5);
        assertTrue(disappearances().isEmpty());
    }

    @Test
    void plainStreamingRemovalDoesNotManufactureDeathCleanup() {
        var monster = monster(4198007);
        fixture.scene.removeEntity(monster, VisionType.VisionType_VISION_MISS);
        fixture.scene.packets.clear();
        advance(5);
        assertTrue(disappearances().isEmpty());
        assertEquals(0, monster.deaths);
        assertEquals(0, fixture.scene.getKilledMonsterCount());
    }

    @Test
    void missingOrDisabledForceDisappearConfigDoesNotOverrideScriptedLifetimes() {
        for (var config : Arrays.asList(null, new Gson().fromJson(
                "{combat:{die:{dieEndTime:2,dieForceDisappearTime:0}}}", ConfigEntityMonster.class))) {
            var monster = new Monster(4198008, config);
            fixture.scene.addEntity(monster);
            kill(monster);
            fixture.scene.packets.clear();
            advance(30);
            assertTrue(disappearances().isEmpty());
        }
    }

    @Test
    void cleanupDoesNotShortenALongerConfiguredDeathAnimation() {
        hilichurl.getCombat().getDie().setDieEndTime(6);
        kill(monster(4198009));
        fixture.scene.packets.clear();
        advance(4);
        assertTrue(disappearances().isEmpty());
        advance(2);
        assertEquals(1, disappearances().size());
    }

    @ParameterizedTest
    @ValueSource(doubles = {-1, Double.NaN, Double.POSITIVE_INFINITY})
    void invalidDeadlinesCannotQueueUnboundedCleanup(double duration) {
        hilichurl.getCombat().getDie().setDieForceDisappearTime(duration);
        kill(monster(4198010));
        fixture.scene.packets.clear();
        assertNull(fixture.scene.getScheduler().getTask(0));
        advance(30);
        assertTrue(disappearances().isEmpty());
    }

    @Test
    void bossDeathsKeepTheirSeparateScriptedCleanup() {
        var boss = new Monster(4198011, hilichurl, "MONSTER_BOSS");
        fixture.scene.addEntity(boss);
        kill(boss);
        fixture.scene.packets.clear();
        advance(5);
        assertTrue(disappearances().isEmpty());
    }

    @Test
    void aDestroyedSceneCannotBroadcastPendingCleanup() {
        kill(monster(4198012));
        fixture.scene.getScriptManager().onDestroy();
        fixture.scene.packets.clear();
        advance(5);
        assertTrue(disappearances().isEmpty());
    }
}
