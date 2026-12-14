package emu.grasscutter.data.excels;

import emu.grasscutter.data.*;
import emu.grasscutter.data.excels.activity.ActivityWatcherData.WatcherTrigger;
import emu.grasscutter.game.props.WatcherTriggerType;
import java.util.*;
import lombok.Getter;

/** World watchers whose progress can be recovered from completed quests. */
@Getter
@ResourceType(name = "WorldWatcherConfigData.json")
public final class WorldWatcherData extends GameResource {
    private int id;
    private int progress;
    private WatcherTrigger triggerConfig;
    private transient Set<Integer> questIds = Set.of();

    @Override
    public void onLoad() {
        questIds = Set.of();
        if (id <= 0 || progress <= 0 || triggerConfig == null || triggerConfig.getTriggerType() == null)
            return;
        triggerConfig.onLoad();
        var type = triggerConfig.getWatcherTriggerType();
        if (type != WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND
                && type != WatcherTriggerType.TRIGGER_FINISH_QUEST_AND
                && type != WatcherTriggerType.TRIGGER_FINISH_QUEST_OR) return;
        var params = triggerConfig.getParamList();
        // These definitions have one comma-separated quest list followed by blank padding.
        if (params.size() != 1) return;
        var ids = new HashSet<Integer>();
        for (String value : params.get(0).split(",", -1)) {
            try {
                int quest = Integer.parseInt(value.trim());
                if (quest <= 0 || !ids.add(quest)) return;
            } catch (NumberFormatException malformed) {
                return;
            }
        }
        if (type == WatcherTriggerType.TRIGGER_FINISH_QUEST_OR ? progress > ids.size() : progress != 1)
            return;
        questIds = Set.copyOf(ids);
    }
}
