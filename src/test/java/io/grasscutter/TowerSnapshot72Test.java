package io.grasscutter;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.tower.*;
import emu.grasscutter.game.tower.*;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TowerAllDataReqOuterClass.TowerAllDataReq;
import emu.grasscutter.net.proto.TowerAllDataRspOuterClass.TowerAllDataRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.recv.HandlerTowerAllDataReq;
import java.util.*;
import org.junit.jupiter.api.*;

class TowerSnapshot72Test extends QuestTestFixture {
    private boolean skip;
    private TowerScheduleData schedule;
    private final Map<Integer, TowerLevelRecord> records = new HashMap<>();
    private Map<Integer, TowerFloorData> floors;
    private Map<Integer, TowerLevelData> levels;

    @BeforeEach
    void startRotation() throws Exception {
        skip = GAME_OPTIONS.tower.skipEntranceFloors;
        GAME_OPTIONS.tower.skipEntranceFloors = false;
        floors = new HashMap<>(GameData.getTowerFloorDataMap());
        levels = new HashMap<>(GameData.getTowerLevelDataMap());
        GameData.getTowerLevelDataMap().clear();
        GameData.getTowerFloorDataMap().clear();
        for (int id : List.of(8, 9)) {
            GameData.getTowerFloorDataMap().put(id, gson.fromJson(
                    "{floorId:" + id + ",levelGroupId:" + id + "}", TowerFloorData.class));
            for (int i = 1; i <= 3; i++) {
                int level = id * 10 + i;
                GameData.getTowerLevelDataMap().put(level, gson.fromJson("{levelId:" + level
                        + ",levelGroupId:" + id + ",levelIndex:" + i + "}", TowerLevelData.class));
            }
        }
        schedule = gson.fromJson("{scheduleId:54,entranceFloorId:[8],schedules:[{floorList:[9]}]}",
                TowerScheduleData.class);
        schedule.onLoad();
        var system = new TowerSystem(player.getServer()) {
            @Override public void load() {}
            @Override public TowerScheduleData getCurrentTowerScheduleData() { return schedule; }
            @Override public Date getScheduleStartTime() { return new Date(1700000000000L); }
            @Override public Date getNextScheduleChangeTime() { return new Date(1701000000000L); }
        };
        replaceField(GameServer.class, player.server, "towerSystem", system);
        replaceField(TowerData.class, player.getTowerData(), "recordMap", records);
        player.getSession().setPlayer(player);
    }

    @AfterEach
    void restoreSchedule() {
        if (floors == null) return;
        GAME_OPTIONS.tower.skipEntranceFloors = skip;
        GameData.getTowerFloorDataMap().clear();
        GameData.getTowerFloorDataMap().putAll(floors);
        GameData.getTowerLevelDataMap().clear();
        GameData.getTowerLevelDataMap().putAll(levels);
    }

    private TowerAllDataRsp query() throws Exception {
        player.packets.clear();
        new HandlerTowerAllDataReq().handle(player.getSession(), new byte[0], new byte[0]);
        assertEquals(1, player.packets.size());
        var reply = player.packets.get(0);
        assertEquals(PacketOpcodes.TowerAllDataRsp, reply.getOpcode());
        return TowerAllDataRsp.parseFrom(reply.getData());
    }

    @Test
    void automaticRefreshReflectsConfiguredSkipWithoutWritingStarsOrForfeitingLoot() throws Exception {
        GAME_OPTIONS.tower.skipEntranceFloors = true;
        var saved = new TowerLevelRecord(8).setLevelStars(81, 1);
        records.put(8, saved);
        var reply = query();
        assertEquals(54, reply.getTowerScheduleId());
        assertEquals(0, reply.getRetcode());
        assertTrue(reply.getIsFinishedEntranceFloor());
        assertEquals(List.of(8, 9), reply.getTowerFloorRecordListList().stream()
                .map(record -> record.getFloorId()).toList());
        assertEquals(Map.of(81, 3, 82, 3, 83, 3), reply.getTowerFloorRecordList(0).getPassedLevelMapMap());
        assertEquals(Map.of(81, 1), saved.getPassedLevelMap());
        assertFalse(saved.isLevelRewarded(81));
        assertEquals(Set.of(8), records.keySet());
        assertEquals(reply, query());
    }

    @Test
    void invalidLegacyChambersCannotUnlockTheNextFloorOrCreateBogusStars() throws Exception {
        var saved = new TowerLevelRecord(8).setLevelStars(0, 6).setLevelStars(81, 2)
                .setLevelStars(82, -1).setLevelStars(83, 8).setLevelStars(91, 3);
        records.put(8, saved);
        var reply = query();
        assertFalse(reply.getIsFinishedEntranceFloor());
        assertEquals(Map.of(81, 2), reply.getTowerFloorRecordList(0).getPassedLevelMapMap());
        assertEquals(List.of(1, 2), reply.getTowerFloorRecordList(0)
                .getPassedLevelRecordList(0).getSatisfiedCondListList());
        assertEquals(5, saved.getPassedLevelMap().size());
    }

    @Test
    void nullLegacyMapsAndRetiredFloorsDoNotPreventAReply() throws Exception {
        var empty = new TowerLevelRecord(8);
        empty.setPassedLevelMap(null);
        records.put(8, empty);
        records.put(9, null);
        records.put(55, new TowerLevelRecord(55));
        var reply = query();
        assertEquals(1, reply.getTowerFloorRecordListCount());
        assertEquals(8, reply.getTowerFloorRecordList(0).getFloorId());
        assertTrue(reply.getTowerFloorRecordList(0).getPassedLevelMapMap().isEmpty());
        assertFalse(reply.getIsFinishedEntranceFloor());
        assertNull(empty.getPassedLevelMap());
    }

    @Test
    void missingScheduleIsAClosedTowerNotAnException() throws Exception {
        schedule = null;
        var reply = query();
        assertEquals(Retcode.RET_TOWER_NOT_OPEN_VALUE, reply.getRetcode());
        assertEquals(0, reply.getTowerFloorRecordListCount());
        assertTrue(records.isEmpty());
    }

    @Test
    void nativeWireSeparatesFloorOpenTimeFromSkipRewards() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(22477, PacketOpcodes.TowerAllDataReq);
        assertEquals(5207, PacketOpcodes.TowerAllDataRsp);
        assertTrue(TowerAllDataReq.parseFrom(new byte[] {56, 1}).getIsInteract());
        records.put(8, new TowerLevelRecord(8).setLevelStars(81, 3).setLevelStars(82, 3));
        var response = query();
        var wire = UnknownFieldSet.parseFrom(response.toByteArray());
        assertEquals(Set.of(2, 5, 6, 7, 8, 14, 257), wire.asMap().keySet());
        assertEquals(List.of(1700000000L), wire.getField(257).getVarintList());
        assertEquals(List.of(1701000000L), wire.getField(5).getVarintList());
        assertEquals(Map.of(9, 1700000000), response.getFloorOpenTimeMapMap());
        assertTrue(response.getSkipFloorGrantedRewardItemMapMap().isEmpty());
        assertTrue(response.getIsFinishedEntranceFloor());
    }
}
