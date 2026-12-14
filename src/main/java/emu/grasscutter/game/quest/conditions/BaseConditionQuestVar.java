package emu.grasscutter.game.quest.conditions;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.GameMainQuest;

public abstract class BaseConditionQuestVar extends BaseCondition {

    protected abstract boolean doCompare(int variable, int cond);

    @Override
    public boolean execute(
            Player owner,
            QuestData questData,
            QuestData.QuestAcceptCondition condition,
            String paramStr,
            int... params) {
        var expected = condition.getParam();
        if (expected == null || expected.length < 2 || !GameMainQuest.isQuestVarSlot(expected[0]))
            return false;
        var main = owner.getQuestManager().getMainQuestById(questData.getMainId());
        return main != null && doCompare(main.getQuestVar(expected[0]), expected[1]);
    }
}
