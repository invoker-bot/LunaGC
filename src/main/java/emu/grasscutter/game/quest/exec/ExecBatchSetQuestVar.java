package emu.grasscutter.game.quest.exec;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.QuestExec;
import emu.grasscutter.game.quest.handlers.QuestExecHandler;
import java.util.LinkedHashMap;

/** Two parallel comma-separated lists. Reject the whole action if any pair is invalid. */
@QuestValueExec(QuestExec.QUEST_EXEC_BATCH_SET_QUEST_VAR)
public final class ExecBatchSetQuestVar extends QuestExecHandler {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestExecParam action, String... args) {
        if (args == null || args.length != 2 || args[0] == null || args[1] == null) return false;
        var slots = args[0].split(",", -1);
        var values = args[1].split(",", -1);
        if (slots.length != values.length) return false;
        var changes = new LinkedHashMap<Integer, Integer>();
        try {
            for (int i = 0; i < slots.length; i++) {
                int slot = Integer.parseInt(slots[i].trim());
                int value = Integer.parseInt(values[i].trim());
                if (changes.putIfAbsent(slot, value) != null) return false;
            }
        } catch (NumberFormatException invalid) {
            return false;
        }
        return quest.getMainQuest().applyQuestVars(changes);
    }
}
