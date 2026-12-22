package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.Rebornable;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SceneEntityAppearNotifyOuterClass.SceneEntityAppearNotify;
import emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.scripts.data.SceneMonster;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;

class SceneAnimalVisibilityTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private AbilityTestFixture fixture;
    private AbilityTestFixture.TestPlayer near, far;

    @BeforeEach
    void setUp() throws Exception {
        fixture = new AbilityTestFixture();
        near = visitor(0);
        far = visitor(650);
    }

    @AfterEach
    void close() {
        fixture.close();
    }

    private AbilityTestFixture.TestPlayer visitor(int x) {
        var player = new AbilityTestFixture.TestPlayer();
        player.setUid(100 + fixture.scene.getPlayers().size());
        player.setScene(fixture.scene);
        player.setWorld(fixture.scene.getWorld());
        player.setSceneLoadState(SceneLoadState.LOADED);
        player.setEnterSceneToken(100);
        player.getPosition().set(x, 0, 0);
        var avatar = new Avatar() {
            @Override public Player getPlayer() { return player; }
            @Override public void save() {}
        };
        player.getTeamManager().getActiveTeam().add(new EntityAvatar(fixture.scene, avatar) {
            @Override public void initAbilities() {}
        });
        fixture.scene.getPlayers().add(player);
        return player;
    }

    private EntityMonster monster(String type, float x, int level) {
        var data = JsonUtils.decode("{\"id\":28010201,\"type\":\"" + type + "\",\"equips\":[]}",
                MonsterData.class);
        var target = new EntityMonster(fixture.scene, data, new Position(x, 0, 0), new Position(), 1) {
            @Override public void initAbilities() {}
            @Override public void recalcStats() {}
            @Override public SceneEntityInfo toProto() {
                return SceneEntityInfo.newBuilder().setEntityId(getId()).build();
            }
        };
        var meta = new SceneMonster();
        target.setFightProperty(FightProperty.FIGHT_PROP_CUR_HP, 1);
        meta.vision_level = level;
        target.setMetaMonster(meta);
        target.setGroupId(133003105);
        return target;
    }

    private static List<VisionType> appearances(List<BasePacket> packets, int id) throws Exception {
        var events = new ArrayList<VisionType>();
        for (var p : packets) {
            if (p.getOpcode() == PacketOpcodes.SceneEntityAppearNotify) {
                var message = SceneEntityAppearNotify.parseFrom(p.getData());
                for (var e : message.getEntityListList())
                    if (e.getEntityId() == id) events.add(message.getAppearType());
            } else if (p.getOpcode() == PacketOpcodes.SceneEntityDisappearNotify) {
                var message = SceneEntityDisappearNotify.parseFrom(p.getData());
                if (message.getEntityListList().contains(id)) events.add(message.getDisappearType());
            }
        }
        return events;
    }

    // Captured on the island. Field 6 contains the runtime monster ID 0x1000079c.
    private static final int OBSERVED_ID = 0x1000079c;
    private static final byte[] ENTITY_REPORT = {48, -100, -113, -128, -128, 1};

    private GameSession reportingSession(Player player) {
        var session = new GameSession(null) {
            @Override public void send(BasePacket packet) { fail("Unexpected direct reply " + packet.getOpcode()); }
        };
        session.setPlayer(player);
        session.setState(GameSession.SessionState.ACTIVE);
        player.setSceneId(player.getScene().getId());
        return session;
    }

    @Test
    void entityHintCanRetireOnlyTheSendersOutOfRangeView() throws Exception {
        Assumptions.assumeTrue(V72);
        var scene = fixture.scene;
        var session = reportingSession(near);
        var router = new GameServerPacketHandler(emu.grasscutter.net.packet.PacketHandler.class);
        far.getPosition().set(near.getPosition());
        var animal = monster("MONSTER_ENV_ANIMAL", 1, 0);
        animal.setId(OBSERVED_ID);
        scene.addEntity(animal);
        scene.showOtherEntities(near);
        scene.showOtherEntities(far);
        near.packets.clear();
        far.packets.clear();
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        assertTrue(near.packets.isEmpty(), "The reporter cannot hide a nearby animal");
        near.getPosition().setX(1000);
        router.handle(session, 9194, new byte[0], new byte[] {48, -128});
        router.handle(session, 9194, new byte[0], new byte[] {48, 1});
        assertTrue(near.packets.isEmpty());
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        assertEquals(List.of(VisionType.VisionType_VISION_REMOVE), appearances(near.packets, OBSERVED_ID));
        assertTrue(far.packets.isEmpty());
        assertSame(animal, scene.getEntityById(OBSERVED_ID));
        assertTrue(animal.isAlive());
        assertTrue(near.getCodex().animalSnapshot().isEmpty());
        assertTrue(near.getCodex().seenMonsterSnapshot().isEmpty());
    }

    @Test
    void anEntityHintCannotKillOrdinaryMonstersOrOperateFromAnOldView() throws Exception {
        Assumptions.assumeTrue(V72);
        var scene = fixture.scene;
        var session = reportingSession(near);
        var router = new GameServerPacketHandler(emu.grasscutter.net.packet.PacketHandler.class);
        var ordinary = monster("MONSTER_ORDINARY", 1, 0);
        ordinary.setId(OBSERVED_ID);
        scene.addEntity(ordinary);
        scene.showOtherEntities(near);
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        assertTrue(ordinary.isAlive());
        assertSame(ordinary, scene.getEntityById(OBSERVED_ID));
        scene.removeEntity(ordinary);
        var animal = monster("MONSTER_ENV_ANIMAL", 1, 0);
        animal.setId(OBSERVED_ID);
        scene.addEntity(animal);
        near.packets.clear();
        near.getPosition().setX(1000);
        near.setEnterSceneToken(101);
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        assertTrue(near.packets.isEmpty());
        assertTrue(animal.isAlive());
    }

    @Test
    void onlyAnActiveHomeSessionCanStartOneRebirthCycle() throws Exception {
        Assumptions.assumeTrue(V72);
        var player = fixture.player;
        var home = new AbilityTestFixture.TestScene((AbilityTestFixture.TestWorld) fixture.scene.getWorld(),
                JsonUtils.decode("{\"id\":2001,\"type\":\"SCENE_HOME_WORLD\"}",
                        emu.grasscutter.data.excels.scene.SceneData.class));
        home.getPlayers().add(player);
        player.setScene(home);
        player.setSceneLoadState(SceneLoadState.LOADED);
        var session = reportingSession(player);
        var router = new GameServerPacketHandler(emu.grasscutter.net.packet.PacketHandler.class);
        var data = JsonUtils.decode("{\"id\":28010201,\"type\":\"MONSTER_ENV_ANIMAL\",\"equips\":[]}",
                MonsterData.class);
        class Pet extends EntityMonster implements Rebornable {
            int hides;
            Pet() { super(home, data, new Position(), new Position(), 1); }
            @Override public void initAbilities() {}
            @Override public void recalcStats() {}
            @Override public Position getRebornPos() { return getPosition(); }
            @Override public int getRebornCD() { return 3; }
            @Override public void onAiKillSelf() { hides++; }
            @Override public void reborn() {}
            @Override public boolean isInCD() { return hides > 0; }
        }
        var pet = new Pet();
        pet.setId(OBSERVED_ID);
        home.getEntities().put(OBSERVED_ID, pet);
        player.setSceneLoadState(SceneLoadState.LOADING);
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        player.setSceneLoadState(SceneLoadState.LOADED);
        var fresh = reportingSession(player);
        router.handle(session, 9194, new byte[0], ENTITY_REPORT);
        router.handle(fresh, 9194, new byte[0], new byte[] {96, -100, -113, -128, -128, 1});
        assertEquals(0, pet.hides);
        router.handle(fresh, 9194, new byte[0], ENTITY_REPORT);
        router.handle(fresh, 9194, new byte[0], ENTITY_REPORT);
        assertEquals(1, pet.hides);
        assertSame(pet, home.getEntityById(OBSERVED_ID));
    }

    @Test
    void oneGroupCanSpanBothPlayersWithoutRepeatingTheEntrySnapshot() throws Exception {
        var scene = fixture.scene;
        var first = monster("MONSTER_ENV_ANIMAL", 3, 0);
        var second = monster("MONSTER_ENV_ANIMAL", 648, 0);
        var ordinary = monster("MONSTER_ORDINARY", 630, 0);
        scene.addEntities(List.of(first, second, ordinary));
        var born = VisionType.VisionType_VISION_BORN;
        assertEquals(List.of(born), appearances(scene.packets, ordinary.getId()));
        assertEquals(V72 ? List.of() : List.of(born), appearances(scene.packets, first.getId()));
        assertTrue(near.packets.isEmpty());
        scene.showOtherEntities(near);
        scene.showOtherEntities(near);
        scene.showOtherEntities(far);
        var meet = VisionType.VisionType_VISION_MEET;
        assertEquals(V72 ? List.of(meet) : List.of(meet, meet), appearances(near.packets, first.getId()));
        assertEquals(V72 ? List.of() : List.of(meet, meet), appearances(near.packets, second.getId()));
        assertEquals(List.of(meet), appearances(far.packets, second.getId()));
        assertEquals(V72 ? List.of() : List.of(meet), appearances(far.packets, first.getId()));
        assertSame(second, scene.getEntityById(second.getId()));
    }

    @Test
    void movementAcrossARadiusDoesNotUnloadOrKillAnAnimal() throws Exception {
        var scene = fixture.scene;
        var radius = Grasscutter.getConfig().server.game.visionOptions[1].visionRange;
        var animal = monster("MONSTER_ENV_ANIMAL", radius, 1);
        scene.showOtherEntities(near);
        scene.showOtherEntities(far);
        scene.addEntity(animal);
        int id = animal.getId();
        var born = VisionType.VisionType_VISION_BORN;
        var remove = VisionType.VisionType_VISION_REMOVE;
        var meet = VisionType.VisionType_VISION_MEET;
        assertEquals(V72 ? List.of(born) : List.of(), appearances(near.packets, id));
        if (V72) {
            assertTrue(scene.hasVisibleMonster(near, animal.getMonsterData().getId()));
            assertFalse(scene.hasVisibleMonster(far, animal.getMonsterData().getId()));
        }
        near.getPosition().setZ(1);
        scene.onTick();
        if (V72) assertFalse(scene.hasVisibleMonster(near, animal.getMonsterData().getId()));
        assertEquals(V72 ? List.of(born, remove) : List.of(), appearances(near.packets, id));
        assertSame(animal, scene.getEntityById(id));
        assertTrue(animal.isAlive());
        near.getPosition().setZ(0);
        scene.showOtherEntities(near);
        scene.removeEntity(animal);
        var death = VisionType.VisionType_VISION_DIE;
        assertEquals(V72 ? List.of(born, remove, meet, death) : List.of(meet), appearances(near.packets, id));
        assertTrue(appearances(far.packets, id).isEmpty());
        assertEquals(V72 ? List.of() : List.of(born, death), appearances(scene.packets, id));
    }

    @Test
    void loadingAndNewEntryTokensKeepTheOldViewSeparate() throws Exception {
        var scene = fixture.scene;
        var animal = monster("MONSTER_ENV_ANIMAL", 5, -1);
        scene.showOtherEntities(near);
        near.setSceneLoadState(SceneLoadState.LOADING);
        near.setEnterSceneToken(101);
        scene.addEntities(List.of(animal));
        assertTrue(appearances(near.packets, animal.getId()).isEmpty());
        near.setSceneLoadState(SceneLoadState.LOADED);
        scene.showOtherEntities(near);
        near.setEnterSceneToken(102);
        scene.showOtherEntities(near);
        var meet = VisionType.VisionType_VISION_MEET;
        var remove = VisionType.VisionType_VISION_REMOVE;
        scene.removeEntities(List.of(animal), remove);
        assertEquals(V72 ? List.of(meet, meet, remove) : List.of(meet, meet),
                appearances(near.packets, animal.getId()));
        assertNull(scene.getEntityById(animal.getId()));
    }

    @Test
    void aReplacementWithTheSameIdCannotBeHiddenByAStaleRemoval() throws Exception {
        var scene = fixture.scene;
        var first = monster("MONSTER_ENV_ANIMAL", 5, 0);
        var replacement = monster("MONSTER_ENV_ANIMAL", 6, 0);
        replacement.setId(first.getId());
        scene.showOtherEntities(near);
        scene.addEntity(first);
        scene.addEntity(replacement);
        scene.removeEntity(first);
        scene.showOtherEntities(near);
        var born = VisionType.VisionType_VISION_BORN;
        assertEquals(V72 ? List.of(born, VisionType.VisionType_VISION_REMOVE, born)
                        : List.of(VisionType.VisionType_VISION_MEET),
                appearances(near.packets, first.getId()));
        assertSame(replacement, scene.getEntityById(first.getId()));
    }

    @Test
    void aDepartedObserverReceivesNoFurtherAppearances() throws Exception {
        var scene = fixture.scene;
        scene.showOtherEntities(near);
        scene.removePlayer(near);
        var animal = monster("MONSTER_ENV_ANIMAL", 5, 0);
        scene.addEntity(animal);
        assertTrue(appearances(near.packets, animal.getId()).isEmpty());
        assertFalse(scene.getPlayers().contains(near));
    }

    @Test
    void ungroupedAndSummonedAnimalsKeepTheirOriginalNotifications() throws Exception {
        var wild = monster("MONSTER_ENV_ANIMAL", 500, 0);
        var summon = monster("MONSTER_ENV_ANIMAL", 500, 0);
        wild.setMetaMonster(null);
        summon.setOwnerEntityId(123);
        fixture.scene.addEntities(List.of(wild, summon));
        for (var entity : List.of(wild, summon)) {
            assertEquals(List.of(VisionType.VisionType_VISION_BORN),
                    appearances(fixture.scene.packets, entity.getId()));
        }
    }
}
