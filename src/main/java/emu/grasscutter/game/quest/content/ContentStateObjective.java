package emu.grasscutter.game.quest.content;

import static emu.grasscutter.game.quest.enums.QuestContent.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.*;

/** Events schedule a check. Their payload cannot supply the actual score, item count or scene. */
@QuestValueContent(value = QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE, aliases = {
        QUEST_CONTENT_ITEM_NUM_EQUAL, QUEST_CONTENT_ITEM_NUM_GREATER, QUEST_CONTENT_ITEM_NUM_LESS,
        QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL, QUEST_CONTENT_QUEST_GLOBAL_VAR_NOT_EQUAL,
        QUEST_CONTENT_QUEST_GLOBAL_VAR_LESS, QUEST_CONTENT_QUEST_GLOBAL_VAR_GREATER
})
public final class ContentStateObjective extends BaseContent {
    @Override
    public boolean execute(GameQuest quest, QuestData.QuestContentCondition condition,
            String paramStr, int... params) {
        var expected = condition.getParam();
        if (expected == null || expected.length == 0 || expected[0] <= 0) return false;
        var player = quest.getOwner();
        int id = expected[0];
        if (condition.getType() == QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE) {
            return player.getSceneLoadState() == Player.SceneLoadState.LOADED
                    && player.getScene() != null && player.getScene().getId() == id;
        }
        if (expected.length < 2) return false;
        int target = expected[1];
        return switch (condition.getType()) {
            case QUEST_CONTENT_ITEM_NUM_EQUAL -> player.getInventory().getItemCountById(id) == target;
            case QUEST_CONTENT_ITEM_NUM_LESS -> player.getInventory().getItemCountById(id) < target;
            case QUEST_CONTENT_ITEM_NUM_GREATER -> player.getInventory().getItemCountById(id) > target;
            case QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL -> variable(player, id) == target;
            case QUEST_CONTENT_QUEST_GLOBAL_VAR_NOT_EQUAL -> variable(player, id) != target;
            case QUEST_CONTENT_QUEST_GLOBAL_VAR_LESS -> variable(player, id) < target;
            case QUEST_CONTENT_QUEST_GLOBAL_VAR_GREATER -> variable(player, id) > target;
            default -> false;
        };
    }

    private static int variable(Player player, int id) {
        var value = player.getQuestGlobalVariables().get(id);
        return value != null ? value : player.getQuestManager().getGlobalVarDefault(id);
    }
}
