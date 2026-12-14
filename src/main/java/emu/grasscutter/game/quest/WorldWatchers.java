package emu.grasscutter.game.quest;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.WorldWatcherData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.WorldWatcherEntryOuterClass.WorldWatcherEntry;
import emu.grasscutter.net.proto.WorldWatcherInfoUpdateNotifyOuterClass.WorldWatcherInfoUpdateNotify;
import java.util.*;

/** Read-only projection of actual quest records. Handbook claims are kept separately. */
public final class WorldWatchers {
    private WorldWatchers() {}

    public static List<WorldWatcherEntry> snapshot(Player player) {
        return collect(player.getQuestManager(), 0, false);
    }

    static void questFinished(Player player, int questId, boolean parent) {
        if (PacketOpcodes.WorldWatcherInfoUpdateNotify <= 0 || questId <= 0) return;
        var updates = collect(player.getQuestManager(), questId, parent);
        if (updates.isEmpty()) return;
        var packet = new BasePacket(PacketOpcodes.WorldWatcherInfoUpdateNotify);
        packet.setData(WorldWatcherInfoUpdateNotify.newBuilder().addAllWatcherList(updates));
        player.sendPacket(packet);
    }

    private static List<WorldWatcherEntry> collect(QuestManager manager, int changed, boolean parent) {
        if (manager == null) return List.of();
        var result = new ArrayList<WorldWatcherEntry>();
        for (WorldWatcherData row : GameData.getWorldWatcherDataMap().values()) {
            var ids = row.getQuestIds();
            if (ids.isEmpty() || (changed != 0 && !ids.contains(changed))) continue;
            var type = row.getTriggerConfig().getWatcherTriggerType();
            boolean main = type == WatcherTriggerType.TRIGGER_FINISH_PARENT_QUEST_AND;
            if (changed != 0 && main != parent) continue;
            int completed = 0;
            for (int id : ids) {
                if (main) {
                    var quest = manager.getMainQuestById(id);
                    if (quest != null && (quest.isFinished()
                            || quest.getState() == ParentQuestState.PARENT_QUEST_STATE_FINISHED))
                        completed++;
                } else {
                    var quest = manager.getQuestById(id);
                    if (quest != null && quest.getState() == QuestState.QUEST_STATE_FINISHED) completed++;
                }
            }
            if (completed == 0) continue;
            if (type != WatcherTriggerType.TRIGGER_FINISH_QUEST_OR && completed != ids.size()) continue;
            result.add(WorldWatcherEntry.newBuilder()
                    .setWatcherId(row.getId())
                    .setCurProgress(Math.min(row.getProgress(), completed))
                    .setTotalProgress(row.getProgress())
                    .build());
        }
        result.sort(Comparator.comparingInt(WorldWatcherEntry::getWatcherId));
        return result;
    }
}
