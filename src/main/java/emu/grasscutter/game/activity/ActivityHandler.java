package emu.grasscutter.game.activity;

import com.esotericsoftware.reflectasm.ConstructorAccess;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.activity.ActivityData;
import emu.grasscutter.data.server.ActivityCondGroup;
import emu.grasscutter.game.activity.condition.ActivityConditionExecutor;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.game.quest.enums.QuestCond;
import emu.grasscutter.net.proto.ActivityInfoOuterClass;

import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.*;
import java.util.stream.Collectors;

@Getter
@Setter
@FieldDefaults(level = AccessLevel.PRIVATE)
public abstract class ActivityHandler {
    /** Must set before initWatchers */
    @Getter ActivityConfigItem activityConfigItem;

    @Getter ActivityData activityData;
    Map<WatcherTriggerType, List<ActivityWatcher>> watchersMap = new HashMap<>();

    public abstract void onProtoBuild(
            PlayerActivityData playerActivityData,
            ActivityInfoOuterClass.ActivityInfo.Builder activityInfo);

    public abstract void onInitPlayerActivityData(PlayerActivityData playerActivityData);

    /**
     * Add newly restored fields to an existing schedule without resetting the player's progress.
     */
    public boolean onLoadPlayerActivityData(PlayerActivityData data) {
        return false;
    }

    /** Runs after activity-specific repairs, including for handlers that override the load hook. */
    public final boolean refreshWatcherProgress(PlayerActivityData data) {
        synchronized (data) {
            boolean changed = false;
            for (var watchers : watchersMap.values())
                for (var watcher : watchers) changed |= watcher.refreshProgress(data);
            return changed;
        }
    }

    public void initWatchers(Map<WatcherTriggerType, ConstructorAccess<?>> activityWatcherTypeMap) {
        activityData = GameData.getActivityDataMap().get(activityConfigItem.getActivityId());

        // add watcher to map by id
        activityData
                .getWatcherDataList()
                .forEach(
                        watcherData -> {
                            var watcherType =
                                    activityWatcherTypeMap.get(
                                            watcherData.getTriggerConfig().getWatcherTriggerType());
                            ActivityWatcher watcher;
                            if (watcherType != null) {
                                watcher = (ActivityWatcher) watcherType.newInstance();
                            } else {
                                watcher = new DefaultWatcher();
                            }

                            watcher.setWatcherId(watcherData.getId());
                            watcher.setActivityHandler(this);
                            watcher.setActivityWatcherData(watcherData);
                            watchersMap.computeIfAbsent(
                                    watcherData.getTriggerConfig().getWatcherTriggerType(),
                                    k -> new ArrayList<>());
                            watchersMap
                                    .get(watcherData.getTriggerConfig().getWatcherTriggerType())
                                    .add(watcher);
                        });
    }

    protected void triggerCondEvents(Player player) {
        if (activityData == null || activityData.getCondGroupId() == null) {
            return;
        }

        var questManager = player.getQuestManager();
        activityData
                .getCondGroupId()
                .forEach(
                        condGroupId -> {
                            var condGroup =
                                    GameData.getActivityCondGroupMap().get((int) condGroupId);
                            if (condGroup != null)
                                condGroup
                                        .getCondIds()
                                        .forEach(
                                                condition ->
                                                        questManager.queueEvent(
                                                                QuestCond.QUEST_COND_ACTIVITY_COND,
                                                                condition));
                        });
    }

    private List<Integer> getActivityConditions() {
        if (activityData == null || activityData.getCondGroupId() == null) {
            return new ArrayList<>();
        }

        return activityData.getCondGroupId().stream()
                .map(condGroupId -> GameData.getActivityCondGroupMap().get((int) condGroupId))
                .filter(Objects::nonNull)
                .map(ActivityCondGroup::getCondIds)
                .flatMap(Collection::stream)
                .toList();
    }

    // TODO handle possible overwrites
    private List<Integer> getMeetConditions(ActivityConditionExecutor conditionExecutor) {
        return conditionExecutor.getMeetActivitiesConditions(getActivityConditions());
    }

    private Map<Integer, PlayerActivityData.WatcherInfo> initWatchersDataForPlayer() {
        return watchersMap.values().stream()
                .flatMap(Collection::stream)
                .map(PlayerActivityData.WatcherInfo::init)
                .collect(Collectors.toMap(PlayerActivityData.WatcherInfo::getWatcherId, y -> y));
    }

    public PlayerActivityData initPlayerActivityData(Player player) {
        PlayerActivityData playerActivityData =
                PlayerActivityData.of()
                        .activityId(activityConfigItem.getActivityId())
                        .scheduleId(activityConfigItem.getScheduleId())
                        .uid(player.getUid())
                        .watcherInfoMap(initWatchersDataForPlayer())
                        .build();

        onInitPlayerActivityData(playerActivityData);
        return playerActivityData;
    }

    public ActivityInfoOuterClass.ActivityInfo toProto(
            PlayerActivityData playerActivityData, ActivityConditionExecutor conditionExecutor) {
        return buildProto(playerActivityData, getMeetConditions(conditionExecutor));
    }

    public ActivityInfoOuterClass.ActivityInfo toProto(
            PlayerActivityData playerActivityData,
            ActivityConditionExecutor conditionExecutor,
            long now) {
        return buildProto(
                playerActivityData,
                conditionExecutor.getMeetActivitiesConditions(getActivityConditions(), now));
    }

    private ActivityInfoOuterClass.ActivityInfo buildProto(
            PlayerActivityData playerActivityData, List<Integer> meetConditions) {
        var proto = ActivityInfoOuterClass.ActivityInfo.newBuilder();
        proto.setActivityId(activityConfigItem.getActivityId())
                .setActivityType(activityConfigItem.getActivityType())
                .setScheduleId(activityConfigItem.getScheduleId())
                .setBeginTime(activityConfigItem.clientBeginTime())
                .setFirstDayStartTime(activityConfigItem.clientBeginTime())
                .setEndTime(activityConfigItem.clientEndTime())
                .addAllMeetCondList(meetConditions);

        if (playerActivityData != null) {
            proto.addAllWatcherInfoList(playerActivityData.getAllWatcherInfoList());
        }

        ActivityCurrencies.appendInfo(activityConfigItem, playerActivityData, proto);

        onProtoBuild(playerActivityData, proto);

        return proto.build();
    }
}
