package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.tower.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TowerAllDataRspOuterClass.TowerAllDataRsp;
import emu.grasscutter.net.proto.TowerCurLevelRecordOuterClass.TowerCurLevelRecord;
import emu.grasscutter.net.proto.TowerFloorRecordOuterClass.TowerFloorRecord;
import emu.grasscutter.net.proto.TowerLevelRecordOuterClass;
import emu.grasscutter.utils.helpers.DateHelper;
import java.util.*;
import java.util.stream.*;

public class PacketTowerAllDataRsp extends BasePacket {

    public PacketTowerAllDataRsp(TowerSystem towerScheduleManager, TowerManager towerManager) {
        super(PacketOpcodes.TowerAllDataRsp);

        var schedule = towerScheduleManager.getCurrentTowerScheduleData();
        if (schedule == null || schedule.getScheduleId() <= 0 || schedule.getEntranceFloorId() == null) {
            setData(TowerAllDataRsp.newBuilder().setRetcode(Retcode.RET_TOWER_NOT_OPEN_VALUE));
            return;
        }
        var entrance = schedule.getEntranceFloorId();
        var rotation = towerScheduleManager.getScheduleFloors();
        var floors = new LinkedHashSet<>(entrance);
        floors.addAll(rotation);
        var start = towerScheduleManager.getScheduleStartTime();
        var end = towerScheduleManager.getNextScheduleChangeTime();
        if (start == null || end == null || !end.after(start) || floors.isEmpty()
                || floors.stream().anyMatch(id -> id == null || id <= 0)) {
            setData(TowerAllDataRsp.newBuilder().setRetcode(Retcode.RET_TOWER_NOT_OPEN_VALUE));
            return;
        }
        var records = towerManager.snapshotRecords(floors);
        var last = entrance.isEmpty() ? null : records.get(entrance.get(entrance.size() - 1));
        var recordList =
                records.values().stream()
                        .map(
                                rec ->
                                        TowerFloorRecord.newBuilder()
                                                .setFloorId(rec.getFloorId())
                                                .setFloorStarRewardProgress(rec.getFloorStarRewardProgress())
                                                .putAllPassedLevelMap(rec.getPassedLevelMap())
                                                .addAllPassedLevelRecordList(
                                                        buildFromPassedLevelMap(rec.getPassedLevelMap()))
                                                .build())
                        .toList();

        var scheduleStart = DateHelper.getUnixTime(start);
        var openTimeMap = new LinkedHashMap<Integer, Integer>();
        for (int floor : rotation) openTimeMap.put(floor, scheduleStart);

        TowerAllDataRsp proto =
                TowerAllDataRsp.newBuilder()
                        .setTowerScheduleId(schedule.getScheduleId())
                        .addAllTowerFloorRecordList(recordList)
                        .setCurLevelRecord(TowerCurLevelRecord.newBuilder().setIsEmpty(true))
                        .setScheduleStartTime(scheduleStart)
                        .setNextScheduleChangeTime(DateHelper.getUnixTime(end))
                        .putAllFloorOpenTimeMap(openTimeMap)
                        .setIsFinishedEntranceFloor(last != null && last.getStarCount() >= 6)
                        .build();

        this.setData(proto);
    }

    private List<TowerLevelRecordOuterClass.TowerLevelRecord> buildFromPassedLevelMap(
            Map<Integer, Integer> map) {
        return map.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(
                        item ->
                                TowerLevelRecordOuterClass.TowerLevelRecord.newBuilder()
                                        .setLevelId(item.getKey())
                                        .addAllSatisfiedCondList(
                                                IntStream.range(1, item.getValue() + 1).boxed().toList())
                                        .build())
                .toList();
    }
}
