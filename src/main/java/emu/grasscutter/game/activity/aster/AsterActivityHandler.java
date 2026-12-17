package emu.grasscutter.game.activity.aster;

import com.esotericsoftware.reflectasm.ConstructorAccess;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.activity.ActivityWatcherData;
import emu.grasscutter.game.activity.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import emu.grasscutter.net.proto.AsterActivityDetailInfoOuterClass.AsterActivityDetailInfo;
import emu.grasscutter.net.proto.AsterLargeDetailInfoOuterClass.AsterLargeDetailInfo;
import emu.grasscutter.net.proto.AsterMidDetailInfoOuterClass.AsterMidDetailInfo;

import emu.grasscutter.server.packet.send.PacketActivityInfoNotify;
import java.util.*;
import java.util.function.Consumer;

@GameActivity(ActivityType.NEW_ACTIVITY_ASTER)
public final class AsterActivityHandler extends ActivityHandler {
    @Override
    public void initWatchers(Map<WatcherTriggerType, ConstructorAccess<?>> watcherTypes) {
        super.initWatchers(watcherTypes);
        if (getActivityConfigItem().getActivityId() != AsterSchedule.ACTIVITY_ID
                || !AsterSchedule.resourcesAvailable())
            throw new IllegalArgumentException("未归的熄星阶段、任务或地图资源缺失");
        getWatchersMap()
                .values()
                .forEach(
                        list ->
                                list.replaceAll(
                                        watcher ->
                                                watcher.getWatcherId() == AsterMilestones.MIDDLE
                                                                || watcher.getWatcherId()
                                                                        == AsterMilestones.LARGE
                                                        ? validatedWatcher(
                                                                watcher.getActivityWatcherData())
                                                        : watcher));
        for (var mission : GameData.getAsterMissionDataMap().values()) {
            var meta = GameData.getActivityWatcherDataMap().get(mission.getWatcherId());
            if (meta == null || meta.isDisuse())
                throw new IllegalArgumentException("未归的熄星任务资源缺失: " + mission.getWatcherId());
            // Gather/reward progress only enters through validated server interactions.
            var watcher = validatedWatcher(meta);
            getWatchersMap()
                    .computeIfAbsent(
                            meta.getTriggerConfig().getWatcherTriggerType(),
                            key -> new ArrayList<>())
                    .add(watcher);
        }
    }

    private ActivityWatcher validatedWatcher(ActivityWatcherData meta) {
        var watcher = new DefaultWatcher();
        watcher.setWatcherId(meta.getId());
        watcher.setActivityWatcherData(meta);
        watcher.setActivityHandler(this);
        return watcher;
    }

    @Override
    public void onInitPlayerActivityData(PlayerActivityData data) {
        data.setDetail(new AsterProgress());
    }

    @Override
    public boolean onLoadPlayerActivityData(PlayerActivityData data) {
        synchronized (data) {
            var progress = AsterSchedule.progress(data);
            boolean changed = false;
            for (var watcher :
                    getWatchersMap().values().stream().flatMap(Collection::stream).toList()) {
                if (!data.getWatcherInfoMap().containsKey(watcher.getWatcherId())) {
                    data.getWatcherInfoMap()
                            .put(
                                    watcher.getWatcherId(),
                                    PlayerActivityData.WatcherInfo.init(watcher));
                    changed = true;
                }
            }
            return AsterMilestones.restore(data, progress) | changed;
        }
    }

    /** Clients without the dedicated Aster notifications read all phases from ActivityInfo. */
    static void sendSceneUpdate(
            Player player, int scheduleId, Consumer<AsterActivityDetailInfo.Builder> update) {
        var manager = player.getActivityManager();
        var current = manager.getInfoProtoByActivityId(AsterSchedule.ACTIVITY_ID);
        // The activity can close or rotate between the scene tick and the snapshot.
        if (scheduleId <= 0 || current.getScheduleId() != scheduleId || !current.hasAsterInfo())
            return;
        var snapshot = current.toBuilder();
        update.accept(snapshot.getAsterInfoBuilder());
        player.sendPacket(new PacketActivityInfoNotify(snapshot.build()));
        manager.triggerActivityConditions();
    }

    @Override
    public void onProtoBuild(PlayerActivityData data, ActivityInfo.Builder info) {
        long now = System.currentTimeMillis();
        int rank = data != null && data.getPlayer() != null ? data.getPlayer().getLevel() : 0;
        // Read the two documents separately before locking the claimant for the remaining fields.
        var mid = AsterMidSceneController.infoForWorld(data, getActivityConfigItem(), rank, now);
        var bigOpen =
                AsterBigSceneController.openForWorld(data, getActivityConfigItem(), rank, now);
        if (data == null) buildInfo(null, info, mid, bigOpen, rank, now);
        else
            synchronized (data) {
                buildInfo(data, info, mid, bigOpen, rank, now);
            }
    }

    private void buildInfo(
            PlayerActivityData data,
            ActivityInfo.Builder info,
            AsterMidDetailInfo mid,
            boolean bigOpen,
            int rank,
            long now) {
        var detail =
                AsterActivityDetailInfo.newBuilder()
                        .setIsSpecialRewardTaken(
                                data != null && AsterSchedule.progress(data).specialRewardTaken())
                        .setAsterLittle(
                                AsterSchedule.littleInfo(data, getActivityConfigItem(), rank, now))
                        .setContentCloseTime(
                                (int)
                                        (AsterSchedule.contentCloseTime(getActivityConfigItem())
                                                / 1000))
                        .setIsContentClosed(
                                now >= AsterSchedule.contentCloseTime(getActivityConfigItem()));
        detail.setAsterMid(mid)
                .setAsterLarge(
                        AsterLargeDetailInfo.newBuilder()
                                .setIsOpen(bigOpen)
                                .setBeginTime(
                                        (int)
                                                (AsterSchedule.beginTime(getActivityConfigItem(), 8)
                                                        / 1000)));
        info.setAsterInfo(detail);
        info.clearWatcherInfoList();
        if (data != null)
            data.getAllWatcherInfoList().stream()
                    .filter(
                            w -> {
                                var mission =
                                        GameData.getAsterMissionDataMap().values().stream()
                                                .filter(m -> m.getWatcherId() == w.getWatcherId())
                                                .findFirst()
                                                .orElse(null);
                                return mission == null
                                        || AsterSchedule.phaseOpen(
                                                        data,
                                                        getActivityConfigItem(),
                                                        rank,
                                                        now,
                                                        mission.getPhase())
                                                && (mission.getPhase() == 1
                                                        || mission.getPhase() == 2
                                                                && AsterMidCamps
                                                                        .resourcesAvailable());
                            })
                    .forEach(info::addWatcherInfoList);
    }
}
