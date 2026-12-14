package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CityData;
import emu.grasscutter.data.excels.InvestigationMonsterData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetInvestigationMonsterReqOuterClass.GetInvestigationMonsterReq;
import emu.grasscutter.net.proto.GetInvestigationMonsterRspOuterClass.GetInvestigationMonsterRsp;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.recv.HandlerGetInvestigationMonsterReq;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.*;

class InvestigationTargetTest extends QuestTestFixture {
    private static final int CITY = 97;
    private static final int ID = 98001;
    private final Map<String, SceneGroup> groups = new ConcurrentHashMap<>();
    private final Map<Integer, SceneData> previousScenes = new HashMap<>();
    private CityData previousCity;
    private InvestigationMonsterData previousTarget;

    @BeforeEach
    void prepareTargets() throws Exception {
        previousCity = GameData.getCityDataMap().put(CITY, gson.fromJson("{cityId:97,sceneId:3}", CityData.class));
        previousTarget = GameData.getInvestigationMonsterDataMap().get(ID);
        var world = new WorldDataSystem(player.server);
        replaceField(WorldDataSystem.class, world, "sceneInvestigationGroupMap", groups);
        replaceField(GameServer.class, player.server, "worldDataSystem", world);
        player.getSession().setPlayer(player);
        groups.put("3_701", group(701, 222));
        groups.put("3_702", group(702, 333));
        target(0);
    }

    @AfterEach
    void restoreTargets() {
        previousScenes.forEach((id, original) -> {
            if (original == null) GameData.getSceneDataMap().remove(id.intValue());
            else GameData.getSceneDataMap().put(id.intValue(), original);
        });
        if (previousCity == null) GameData.getCityDataMap().remove(CITY);
        else GameData.getCityDataMap().put(CITY, previousCity);
        if (previousTarget == null) GameData.getInvestigationMonsterDataMap().remove(ID);
        else GameData.getInvestigationMonsterDataMap().put(ID, previousTarget);
    }

    private void target(int requiredQuest) {
        var target = gson.fromJson(
                "{id:98001,cityId:97,groupIdList:[701,702],monsterIdList:[111,222,333],"
                        + "unlockParentQuestId:" + requiredQuest + "}", InvestigationMonsterData.class);
        target.onLoad();
        GameData.getInvestigationMonsterDataMap().put(ID, target);
    }

    private void alternative(int scene, String type, int monster) {
        var data = gson.fromJson("{id:" + scene + ",type:'" + type + "'}", SceneData.class);
        previousScenes.put(scene, GameData.getSceneDataMap().put(scene, data));
        groups.put(scene + "_701", group(701, monster));
    }

    @Test
    void aCityMayListTargetsFromAnotherWorldWithoutMovingThePlayer() throws Exception {
        var original = player.getScene();
        groups.remove("3_701");
        alternative(97001, "SCENE_WORLD", 222);
        alternative(97002, "SCENE_DUNGEON", 111);
        var found = query(CITY).getMonsterList(0);
        var info = found.getInvestigationMonsterDetailList(0).getMonsterConfig();
        assertEquals(CITY, found.getCityId());
        assertEquals(97001, info.getSceneId());
        assertEquals(701, info.getGroupId());
        assertEquals(222, info.getMonsterId());
        assertSame(original, player.getScene());
        assertFalse(groups.containsKey("3_701"));
    }

    @Test
    void ambiguousGroupsFallThroughAndLocalGroupsKeepPriority() throws Exception {
        alternative(97001, "SCENE_WORLD", 111);
        alternative(97002, "SCENE_WORLD", 333);
        var local = query(CITY).getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(3, local.getMonsterConfig().getSceneId());
        assertEquals(222, local.getMonsterConfig().getMonsterId());
        groups.remove("3_701");
        var next = query(CITY).getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(3, next.getMonsterConfig().getSceneId());
        assertEquals(702, next.getMonsterConfig().getGroupId());
        assertFalse(groups.containsKey("3_701"));
    }

    @Test
    void aQuestLockedTargetCannotExposeAnAlternateScene() throws Exception {
        target(99009);
        groups.remove("3_701");
        alternative(97001, "SCENE_WORLD", 111);
        var row = query(CITY).getMonsterList(0);
        assertEquals(1, row.getLockStateValue());
        assertEquals(0, row.getInvestigationMonsterDetailListCount());
        assertFalse(groups.containsKey("3_701"));
    }

    private SceneGroup group(int id, int monsterId) {
        var group = SceneGroup.of(id);
        var monster = new SceneMonster();
        monster.monster_id = monsterId;
        monster.config_id = 1;
        monster.level = 7;
        monster.pos = new Position(21, 42, 63);
        group.monsters = Map.of(1, monster);
        group.gadgets = Map.of();
        return group;
    }

    private BasePacket request(byte[] payload) throws Exception {
        player.packets.clear();
        new HandlerGetInvestigationMonsterReq().handle(player.getSession(), new byte[0], payload);
        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(PacketOpcodes.GetInvestigationMonsterRsp, packet.getOpcode());
        return packet;
    }

    private GetInvestigationMonsterRsp query(int... cities) throws Exception {
        var payload = GetInvestigationMonsterReq.newBuilder().setIsForMark(true);
        for (int city : cities) payload.addCityIdList(city);
        return GetInvestigationMonsterRsp.parseFrom(request(payload.build().toByteArray()).getData());
    }

    @Test
    void secondaryMonsterIdsAndLaterGroupsRemainDiscoverable() throws Exception {
        var result = query(CITY);
        assertEquals(1, result.getMonsterListCount());
        var detail = result.getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(222, detail.getMonsterConfig().getMonsterId());
        assertEquals(701, detail.getMonsterConfig().getGroupId());
        groups.get("3_701").monsters = Map.of();
        var next = query(CITY).getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(333, next.getMonsterConfig().getMonsterId());
        assertEquals(702, next.getMonsterConfig().getGroupId());
        assertEquals(3, next.getMonsterConfig().getSceneId());
        assertEquals(42, next.getPos().getY());
        groups.get("3_702").monsters = Map.of();
        assertEquals(0, query(CITY).getMonsterListCount());
    }

    @Test
    void duplicateCitiesReturnOnlyOneTargetAndPreserveMarkMode() throws Exception {
        groups.put("3_701", group(701, 111));
        var reply = query(CITY, CITY);
        assertTrue(reply.getIsForMark());
        assertEquals(1, reply.getMonsterListCount());
        assertEquals(0, query(99999).getMonsterListCount());
    }

    @Test
    void prerequisiteLocksPositionsUntilTheQuestIsComplete() throws Exception {
        groups.put("3_701", group(701, 111));
        target(97801);
        var locked = query(CITY).getMonsterList(0);
        assertEquals(1, locked.getLockStateValue());
        assertEquals(0, locked.getInvestigationMonsterDetailListCount());
        var main = new GameMainQuest();
        player.getQuestManager().getMainQuests().put(97801, main);
        assertEquals(1, query(CITY).getMonsterList(0).getLockStateValue());
        replaceField(GameMainQuest.class, main, "isFinished", true);
        var open = query(CITY).getMonsterList(0);
        assertEquals(0, open.getLockStateValue());
        assertEquals(1, open.getInvestigationMonsterDetailListCount());
    }

    @Test
    void onlyTheSelectedBossCanSupplyTheChestCostAndLimit() throws Exception {
        var target = GameData.getInvestigationMonsterDataMap().get(ID);
        replaceField(InvestigationMonsterData.class, target, "monsterCategory", "Boss");
        var gadget = new SceneGadget();
        gadget.boss_chest = new SceneBossChest();
        gadget.boss_chest.monster_config_id = 5;
        gadget.boss_chest.resin = 40;
        gadget.boss_chest.take_num = 3;
        groups.get("3_701").gadgets = Map.of(9, gadget);
        var other = query(CITY).getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(0, other.getResin());
        assertEquals(0, other.getMaxBossChestNum());
        gadget.boss_chest.monster_config_id = 1;
        var ours = query(CITY).getMonsterList(0).getInvestigationMonsterDetailList(0);
        assertEquals(40, ours.getResin());
        assertEquals(3, ours.getMaxBossChestNum());
        if (BuildConfig.VERSION.equals("7.2.0")) {
            var wire = UnknownFieldSet.parseFrom(ours.toByteArray());
            assertEquals(List.of(40L), wire.getField(9).getVarintList());
            assertEquals(List.of(3L), wire.getField(14).getVarintList());
        }
    }

    @Test
    void native72RequestAndNestedReplyUseCurrentFields() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(29386, PacketOpcodes.GetInvestigationMonsterReq);
        assertEquals(22631, PacketOpcodes.GetInvestigationMonsterRsp);
        var reply = UnknownFieldSet.parseFrom(request(new byte[] {0x6a, 1, CITY, 0x20, 1}).getData());
        assertEquals(List.of(1L), reply.getField(9).getVarintList());
        var row = nested(reply, 5);
        assertEquals(List.of((long) CITY), row.getField(8).getVarintList());
        assertEquals(List.of((long) ID), row.getField(15).getVarintList());
        var detail = nested(row, 1898);
        assertTrue(detail.hasField(12));
        assertEquals(List.of(1L), detail.getField(6).getVarintList());
        var config = nested(detail, 15);
        assertEquals(List.of(3L), config.getField(13).getVarintList());
        assertEquals(List.of(701L), config.getField(15).getVarintList());
        assertEquals(List.of(222L), config.getField(5).getVarintList());
    }

    private UnknownFieldSet nested(UnknownFieldSet parent, int tag) throws Exception {
        var entries = parent.getField(tag).getLengthDelimitedList();
        assertEquals(1, entries.size());
        return UnknownFieldSet.parseFrom(entries.get(0));
    }
}
