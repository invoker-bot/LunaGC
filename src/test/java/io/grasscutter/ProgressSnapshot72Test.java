package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BattlePassMissionData;
import emu.grasscutter.data.excels.achievement.AchievementData;
import emu.grasscutter.game.achievement.*;
import emu.grasscutter.game.battlepass.BattlePassManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.BattlePassMissionStatus;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AchievementAllDataNotifyOuterClass.AchievementAllDataNotify;
import emu.grasscutter.net.proto.AchievementOuterClass.Achievement.Status;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.net.proto.TakeBattlePassMissionPointReqOuterClass.TakeBattlePassMissionPointReq;
import emu.grasscutter.net.proto.TakeBattlePassMissionPointRspOuterClass.TakeBattlePassMissionPointRsp;
import emu.grasscutter.server.packet.recv.HandlerTakeBattlePassMissionPointReq;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.junit.jupiter.api.*;

class ProgressSnapshot72Test extends QuestTestFixture {
    private Map<Integer, AchievementData> previous;
    private Map<Integer, BattlePassMissionData> missions;
    private Achievements achievements;
    private BattlePassManager pass;

    @BeforeEach
    void setupProgress() throws Exception {
        previous = new HashMap<>(GameData.getAchievementDataMap());
        missions = new HashMap<>(GameData.getBattlePassMissionDataMap());
        GameData.getAchievementDataMap().clear();
        GameData.getBattlePassMissionDataMap().clear();
        for (int id : List.of(1001, 1002, 1003)) {
            var definition = gson.fromJson("{id:" + id + ",progress:10,isDisuse:" + (id == 1003) + "}",
                    AchievementData.class);
            GameData.getAchievementDataMap().put(id, definition);
            var mission = gson.fromJson("{id:" + id + ",progress:1,addPoint:120,isDisuse:" + (id == 1003)
                    + ",refreshType:'BATTLE_PASS_MISSION_REFRESH_DAILY',"
                    + "triggerConfig:{triggerType:'TRIGGER_LOGIN',paramList:[]}}", BattlePassMissionData.class);
            mission.onLoad();
            GameData.getBattlePassMissionDataMap().put(id, mission);
        }
        player.getSession().setPlayer(player);
        achievements = Achievements.of().uid(player.getUid()).achievementList(new HashMap<>())
                .takenGoalRewardIdList(new ArrayList<>()).build();
        replaceField(Player.class, player, "achievements", achievements);
        pass = new BattlePassManager(player);
        replaceField(Player.class, player, "battlePassManager", pass);
        player.packets.clear();
    }

    @AfterEach
    void restoreProgress() {
        if (previous == null) return;
        GameData.getAchievementDataMap().clear();
        GameData.getAchievementDataMap().putAll(previous);
        GameData.getBattlePassMissionDataMap().clear();
        GameData.getBattlePassMissionDataMap().putAll(missions);
    }

    private byte[] packet(int opcode) {
        return player.packets.stream().filter(p -> p.getOpcode() == opcode).reduce((a, b) -> b)
                .orElseThrow().getData();
    }

    @Test
    void loginRepairsOmittedAchievementCollectionsBeforeRegisteringNewDefinitions() throws Exception {
        achievements.setAchievementList(null);
        achievements.setTakenGoalRewardIdList(null);
        achievements.onLogin(player);
        var data = AchievementAllDataNotify.parseFrom(packet(PacketOpcodes.AchievementAllDataNotify));
        assertEquals(2, data.getAchievementListCount());
        assertEquals(Set.of(1001, 1002), achievements.getAchievementList().keySet());
        assertTrue(achievements.getTakenGoalRewardIdList().isEmpty());
    }

    @Test
    void snapshotKeepsEarnedRewardsAndOmitsRetiredOrUnknownRowsWithoutDroppingSavedHistory() throws Exception {
        var rows = achievements.getAchievementList();
        rows.put(1001, new Achievement(Status.REWARD_TAKEN, 1001, 10, 10, 1700000000));
        rows.put(1002, new Achievement(Status.UNFINISHED, 1002, 10, -2, 0));
        rows.put(1003, new Achievement(Status.FINISHED, 1003, 10, 10, 1700000000));
        rows.put(1004, new Achievement(Status.FINISHED, 1004, 10, 10, 1700000000));
        achievements.getTakenGoalRewardIdList().addAll(List.of(2, 2, 0, 1));
        achievements.onLogin(player);
        var data = AchievementAllDataNotify.parseFrom(packet(PacketOpcodes.AchievementAllDataNotify));
        assertEquals(2, data.getAchievementListCount());
        assertEquals(1001, data.getAchievementList(0).getId());
        assertEquals(Status.REWARD_TAKEN, data.getAchievementList(0).getStatus());
        assertEquals(1700000000, data.getAchievementList(0).getFinishTimestamp());
        assertEquals(0, data.getAchievementList(1).getCurProgress());
        assertEquals(List.of(1, 2), data.getRewardTakenGoalIdListList());
        assertEquals(-2, rows.get(1002).getCurProgress());
        assertEquals(4, rows.size());
        assertEquals(4, achievements.getTakenGoalRewardIdList().size());
    }

    @Test
    void aBadMissionCannotBreakLoginOrAppearAsUnsignedProgress() throws Exception {
        pass.getMissions().put(1001, null);
        pass.loadMissionById(1002).setProgress(-8);
        pass.loadMissionById(1003).setProgress(1);
        var data = BattlePassAllDataNotify.parseFrom(new PacketBattlePassAllDataNotify(player).getData());
        assertTrue(data.getHaveCurSchedule());
        assertEquals(2, data.getMissionListCount());
        for (var mission : data.getMissionListList()) {
            assertTrue(mission.getMissionId() == 1001 || mission.getMissionId() == 1002);
            assertEquals(0, mission.getCurProgress());
        }
        assertEquals(-8, pass.getMissions().get(1002).getProgress());
    }

    @Test
    void missionPointsAreOnlyGrantedOnceAcrossDuplicateAndRepeatedRequests() throws Exception {
        var mission = pass.loadMissionById(1001);
        mission.setProgress(1);
        mission.setStatus(BattlePassMissionStatus.MISSION_STATUS_FINISHED);
        var request = TakeBattlePassMissionPointReq.newBuilder().addMissionIdList(1001)
                .addMissionIdList(1001).build().toByteArray();
        var handler = new HandlerTakeBattlePassMissionPointReq();
        handler.handle(player.getSession(), new byte[0], request);
        var first = TakeBattlePassMissionPointRsp.parseFrom(packet(PacketOpcodes.TakeBattlePassMissionPointRsp));
        assertEquals(List.of(1001), first.getMissionIdListList());
        assertEquals(120, pass.getCyclePoints());
        assertEquals(BattlePassMissionStatus.MISSION_STATUS_POINT_TAKEN, mission.getStatus());
        player.packets.clear();
        handler.handle(player.getSession(), new byte[0], request);
        assertEquals(0, TakeBattlePassMissionPointRsp.parseFrom(packet(PacketOpcodes.TakeBattlePassMissionPointRsp))
                .getMissionIdListCount());
        assertEquals(120, pass.getCyclePoints());
    }

    @Test
    void progressArithmeticDoesNotWrapAtTheIntegerLimit() {
        var mission = pass.loadMissionById(1001);
        mission.setProgress(Integer.MAX_VALUE - 1);
        mission.addProgress(10, Integer.MAX_VALUE);
        assertEquals(Integer.MAX_VALUE, mission.getProgress());
        mission.addProgress(Integer.MIN_VALUE, Integer.MAX_VALUE);
        assertEquals(0, mission.getProgress());
    }

    @Test
    void wireSeparatesAchievementStatusFromProgressAndMissionClaims() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(4164, PacketOpcodes.AchievementAllDataNotify);
        assertEquals(4301, PacketOpcodes.AchievementUpdateNotify);
        assertEquals(8477, PacketOpcodes.BattlePassAllDataNotify);
        assertEquals(9580, PacketOpcodes.BattlePassMissionUpdateNotify);
        assertEquals(23165, PacketOpcodes.BattlePassCurScheduleUpdateNotify);
        assertEquals(4994, PacketOpcodes.TakeBattlePassMissionPointReq);
        assertEquals(21012, PacketOpcodes.TakeBattlePassMissionPointRsp);
        var row = new Achievement(Status.FINISHED, 1001, 10, 10, 1700000000);
        var wire = UnknownFieldSet.parseFrom(row.toProto().toByteArray());
        assertEquals(Set.of(4, 6, 7, 8, 9), wire.asMap().keySet());
        assertEquals(List.of(2L), wire.getField(7).getVarintList());
        assertEquals(List.of(1001L), wire.getField(9).getVarintList());
        var passData = UnknownFieldSet.parseFrom(new PacketBattlePassAllDataNotify(player).getData());
        assertEquals(2, passData.getField(4).getLengthDelimitedList().size());
        assertEquals(1, passData.getField(9).getLengthDelimitedList().size());
        assertEquals(List.of(1L), passData.getField(5).getVarintList());
    }
}
