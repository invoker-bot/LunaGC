package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.activity.ActivityConfigItem;
import emu.grasscutter.game.activity.PlayerActivityData;
import emu.grasscutter.game.activity.salesman.SalesmanActivityHandler;
import emu.grasscutter.game.activity.salesman.SalesmanSchedule;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import emu.grasscutter.net.proto.GetActivityInfoRspOuterClass.GetActivityInfoRsp;
import emu.grasscutter.net.proto.MusicGameRecordOuterClass.MusicGameRecord;
import emu.grasscutter.net.proto.SalesmanStatusTypeOuterClass.SalesmanStatusType;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.junit.jupiter.api.*;

class ActivitySnapshot72Test {
    @BeforeEach
    void profile() {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
    }

    private static UnknownFieldSet child(UnknownFieldSet data, int tag) throws Exception {
        var values = data.getField(tag).getLengthDelimitedList();
        assertEquals(1, values.size(), "nested field " + tag);
        return UnknownFieldSet.parseFrom(values.get(0));
    }

    private static void value(UnknownFieldSet data, int tag, long expected) {
        assertEquals(List.of(expected), data.getField(tag).getVarintList(), "field " + tag);
    }

    @Test
    void schedulesCarryTheCorrectIdsAndTheTwoDifferentDates() throws Exception {
        var config = new ActivityConfigItem();
        config.setActivityId(5072);
        config.setScheduleId(5072001);
        config.setBeginTime(new Date(1_600_000_000_000L));
        config.setEndTime(new Date(1_900_000_000_000L));
        config.onLoad();
        var packet = new PacketActivityScheduleInfoNotify(List.of(config), 1_700_000_000_000L);
        assertEquals(23766, packet.getOpcode());
        var row = child(UnknownFieldSet.parseFrom(packet.getData()), 4);
        assertEquals(Set.of(4, 5, 10, 11, 12), row.asMap().keySet());
        value(row, 4, 1_600_000_000);
        value(row, 5, 5072);
        value(row, 10, 5072001);
        value(row, 11, 1_900_000_000);
        value(row, 12, 1);
        config.setDisabled(true);
        var closed = new PacketActivityScheduleInfoNotify(List.of(config), 1_700_000_000_000L);
        assertFalse(child(UnknownFieldSet.parseFrom(closed.getData()), 4).hasField(12));
    }

    @Test
    void watcherSnapshotAndUpdatesUseTheSameProgressFields() throws Exception {
        var watcher = PlayerActivityData.WatcherInfo.of().watcherId(123).totalProgress(13)
                .curProgress(7).isTakenReward(true).build();
        var update = new PacketActivityUpdateWatcherNotify(5072, watcher);
        assertEquals(24207, update.getOpcode());
        var wire = UnknownFieldSet.parseFrom(update.getData());
        value(wire, 3, 5072);
        var progress = child(wire, 6);
        value(progress, 1, 123);
        value(progress, 2, 13);
        value(progress, 9, 1);
        value(progress, 14, 7);
        var info = ActivityInfo.newBuilder().setBeginTime(100).setEndTime(101)
                .setFirstDayStartTime(95).addWatcherInfoList(watcher.toProto())
                .putActivityCoinMap(121, 50).build();
        var snapshot = UnknownFieldSet.parseFrom(info.toByteArray());
        assertEquals(progress, child(snapshot, 9));
        value(snapshot, 6, 100);
        value(snapshot, 15, 101);
        value(snapshot, 249, 95);
        value(child(snapshot, 1208), 1, 121);
        value(child(snapshot, 1208), 2, 50);
    }

    @Test
    void musicRecordsRemainNestedInTheActivityInBothReplyTypes() throws Exception {
        var info = ActivityInfo.newBuilder().setActivityId(5072);
        info.getMusicGameInfoBuilder().putMusicGameRecordMap(35, MusicGameRecord.newBuilder()
                .setMaxScore(907).setMaxCombo(24).setIsUnlock(true).build());
        var state = info.build();
        var push = child(UnknownFieldSet.parseFrom(new PacketActivityInfoNotify(state).getData()), 13);
        assertEquals(26746, PacketOpcodes.GetActivityInfoRsp);
        var rsp = GetActivityInfoRsp.newBuilder().addActivityInfoList(state).setRetcode(14).build();
        var response = UnknownFieldSet.parseFrom(rsp.toByteArray());
        value(response, 4, 14);
        assertEquals(push, child(response, 2));
        var entry = child(child(push, 1753), 1);
        value(entry, 1, 35);
        var song = child(entry, 2);
        value(song, 1, 907);
        value(song, 2, 24);
        value(song, 3, 1);
    }

    @Test
    void deliveryRemainsVisibleAfterRebuildingTheActivitySnapshot() throws Exception {
        long now = System.currentTimeMillis();
        var config = new ActivityConfigItem();
        config.setActivityId(5003);
        config.setScheduleId(5003009);
        config.setBeginTime(new Date(now - java.time.Duration.ofDays(8).toMillis()));
        config.setEndTime(new Date(now + java.time.Duration.ofDays(1).toMillis()));
        config.onLoad();
        var handler = new SalesmanActivityHandler();
        handler.setActivityConfigItem(config);
        var data = PlayerActivityData.of().activityId(5003).scheduleId(5003009).build();
        handler.onInitPlayerActivityData(data);
        var progress = SalesmanSchedule.progress(data);
        assertTrue(progress.deliver(7));
        data.setDetail(progress);
        assertTrue(SalesmanActivityHandler.detail(data, config, now).getKOPLLPLDGGH());
        var info = ActivityInfo.newBuilder();
        handler.onProtoBuild(data, info);
        var wire = child(UnknownFieldSet.parseFrom(info.build().toByteArray()), 14);
        assertEquals(Set.of(1, 2, 11), wire.asMap().keySet());
        value(wire, 1, 1);
        value(wire, 2, 3);
        value(wire, 11, 7);
    }

    @Test
    void replayDetailsUseTheirOwn72Tags() throws Exception {
        var info = ActivityInfo.newBuilder();
        info.getCrucibleInfoBuilder().setBattleWorldLevel(6).getPosBuilder().setX(5);
        var crucible = child(UnknownFieldSet.parseFrom(info.build().toByteArray()), 7);
        value(crucible, 4, 6);
        assertTrue(crucible.hasField(3));

        info.getSalesmanInfoBuilder().setDayIndex(7).putSelectedRewardIdMap(2, 22)
                .setStatus(SalesmanStatusType.SALESMAN_STATUS_DELIVERED);
        var salesman = child(UnknownFieldSet.parseFrom(info.build().toByteArray()), 14);
        value(salesman, 2, 3);
        value(salesman, 11, 7);
        value(child(salesman, 13), 2, 22);

        var aster = info.getAsterInfoBuilder().setContentCloseTime(600)
                .setIsSpecialRewardTaken(true).setIsContentClosed(true);
        aster.getAsterLittleBuilder().setStageId(17).setBeginTime(100).setStageBeginTime(110);
        var mid = aster.getAsterMidBuilder().setIsOpen(true).setCollectCount(5).setBeginTime(200);
        mid.addCampListBuilder().setCampId(19).getPosBuilder().setZ(33);
        aster.getAsterLargeBuilder().setIsOpen(true).setBeginTime(300);
        var detail = child(UnknownFieldSet.parseFrom(info.build().toByteArray()), 1143);
        assertEquals(Set.of(1, 2, 3, 8, 9, 10), detail.asMap().keySet());
        value(child(detail, 1), 2, 17);
        value(child(detail, 1), 4, 100);
        value(child(detail, 1), 5, 110);
        value(child(detail, 2), 3, 5);
        value(child(detail, 2), 4, 200);
        value(child(child(detail, 2), 2), 1, 19);
        assertTrue(child(child(detail, 2), 2).hasField(2));
        value(child(detail, 3), 2, 300);
        value(detail, 10, 600);
    }
}
