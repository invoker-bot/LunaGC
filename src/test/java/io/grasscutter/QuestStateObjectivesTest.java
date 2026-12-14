package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.inventory.Inventory;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.proto.PostEnterSceneReqOuterClass.PostEnterSceneReq;
import emu.grasscutter.server.packet.recv.HandlerPostEnterSceneReq;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class QuestStateObjectivesTest extends QuestTestFixture {
    private static final String ACTION = "{type:'QUEST_CONTENT_INTERACT_GADGET',param:[70710031]}";

    @ParameterizedTest
    @CsvSource({"QUEST_GLOBAL_VAR_EQUAL, 160, 4, 5", "QUEST_GLOBAL_VAR_GREATER, 161, 7, 4",
            "QUEST_GLOBAL_VAR_LESS, 162, 2, 4", "QUEST_GLOBAL_VAR_NOT_EQUAL, 172, 8, 4"})
    void globalVariableProgressFollowsTheSaveAndCanRevert(
            String test, int code, int matching, int other) throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_" + test
                + "',param:[701204,4],count:2}," + ACTION + "]", "[]", "LOGIC_AND");
        var conditions = quest.getQuestData().getFinishCond();
        assertEquals(2, conditions.size());
        assertEquals(code, conditions.get(0).getType().getValue());
        var manager = player.getQuestManager();
        manager.setQuestGlobalVarValue(701204, matching);
        drain();
        assertArrayEquals(new int[] {2, 0}, quest.getFinishProgressList());
        manager.setQuestGlobalVarValue(701204, other);
        drain();
        assertArrayEquals(new int[] {0, 0}, quest.getFinishProgressList());
        event(conditions.get(0).getType(), "", 701204, matching);
        assertArrayEquals(new int[] {0, 0}, quest.getFinishProgressList());
        event(QuestContent.QUEST_CONTENT_INTERACT_GADGET, 70710031);
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
        manager.setQuestGlobalVarValue(701204, matching);
        drain();
        assertEquals(QuestState.QUEST_STATE_FINISHED, stored(quest).getState());
    }

    @Test
    void oneGlobalChangeChecksAllFailureConditionsBeforeFinishing() throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL',param:[77117,7]}]",
                "[{type:'QUEST_CONTENT_QUEST_GLOBAL_VAR_GREATER',param:[77117,2]}]", "LOGIC_AND");
        player.getQuestManager().setQuestGlobalVarValue(77117, 7);
        drain();
        assertEquals(QuestState.QUEST_STATE_FAILED, quest.getState());
        assertEquals(QuestState.QUEST_STATE_FAILED, stored(quest).getState());
    }

    @Test
    void oneChapterChangeChecksAllFailureConditionsBeforeFinishing() throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_QUEST_VAR_EQUAL',param:[6,7]}]",
                "[{type:'QUEST_CONTENT_QUEST_VAR_GREATER',param:[6,2]}]", "LOGIC_AND");
        quest.getMainQuest().setQuestVar(6, 7);
        drain();
        assertEquals(QuestState.QUEST_STATE_FAILED, quest.getState());
        assertEquals(QuestState.QUEST_STATE_FAILED, stored(quest).getState());
    }

    @Test
    void anotherObjectiveCannotFinishWithStaleInventoryProgress() throws Exception {
        var counts = new HashMap<Integer, Integer>();
        replaceField(Player.class, player, "inventory", new Inventory(player) {
            @Override public int getItemCountById(int id) { return counts.getOrDefault(id, 0); }
        });
        var quest = controlled("[{type:'QUEST_CONTENT_ITEM_NUM_EQUAL',param:[121363,3]},"
                + ACTION + "]", "[]", "LOGIC_AND");
        counts.put(121363, 3);
        event(QuestContent.QUEST_CONTENT_OBTAIN_ITEM, 121363);
        assertArrayEquals(new int[] {1, 0}, quest.getFinishProgressList());
        counts.remove(121363);
        event(QuestContent.QUEST_CONTENT_INTERACT_GADGET, 70710031);
        assertArrayEquals(new int[] {0, 1}, quest.getFinishProgressList());
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, stored(quest).getState());
    }

    @Test
    void preexistingValuesAreCheckedForBothFailureAndCompletionWithoutWritingDefaults()
            throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_QUEST_GLOBAL_VAR_EQUAL',param:[77115,0]},"
                + ACTION + "]", "[{type:'QUEST_CONTENT_QUEST_GLOBAL_VAR_GREATER',param:[77116,1]}]",
                "LOGIC_AND");
        var manager = player.getQuestManager();
        manager.checkQuestAlreadyFulfilled(quest);
        drain();
        assertArrayEquals(new int[] {1, 0}, quest.getFinishProgressList());
        assertFalse(player.getQuestGlobalVariables().containsKey(77115));
        player.getQuestGlobalVariables().put(77116, 2);
        manager.checkQuestAlreadyFulfilled(quest);
        drain();
        assertEquals(QuestState.QUEST_STATE_FAILED, stored(quest).getState());
    }

    @ParameterizedTest
    @CsvSource({"EQUAL,168,3,2", "GREATER,169,4,3", "LESS,170,2,3"})
    void quantitiesRefreshOnBothAddingAndRemovingAnItem(
            String comparison, int code, int match, int other) throws Exception {
        var counts = new HashMap<Integer, Integer>();
        replaceField(Player.class, player, "inventory", new Inventory(player) {
            @Override public int getItemCountById(int id) { return counts.getOrDefault(id, 0); }
        });
        var quest = controlled("[{type:'QUEST_CONTENT_ITEM_NUM_" + comparison
                + "',param:[121363,3]}," + ACTION + "]", "[]", "LOGIC_AND");
        var rules = quest.getQuestData().getFinishCond();
        assertEquals(2, rules.size());
        assertEquals(code, rules.get(0).getType().getValue());
        counts.put(121363, match);
        event(QuestContent.QUEST_CONTENT_OBTAIN_ITEM, "", 121363, 999);
        assertArrayEquals(new int[] {1, 0}, quest.getFinishProgressList());
        counts.put(121363, other);
        event(QuestContent.QUEST_CONTENT_ITEM_LESS_THAN, "", 121363, match);
        assertArrayEquals(new int[] {0, 0}, quest.getFinishProgressList());
        event(QuestContent.QUEST_CONTENT_INTERACT_GADGET, 70710031);
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
        counts.put(121363, match);
        event(QuestContent.QUEST_CONTENT_ITEM_LESS_THAN, "", 121363, 0);
        assertEquals(QuestState.QUEST_STATE_FINISHED, stored(quest).getState());
    }

    @Test
    void postEnterUsesTheLoadedSceneAndClearsPreviousSceneProgress() throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_PRESENT_AT_SPECIFIC_SCENE',param:[3,0]},"
                + ACTION + "]", "[]", "LOGIC_AND");
        var rules = quest.getQuestData().getFinishCond();
        assertEquals(2, rules.size());
        var type = rules.get(0).getType();
        assertEquals(177, type.getValue());
        player.setSceneLoadState(Player.SceneLoadState.LOADING);
        event(type, 3);
        assertArrayEquals(new int[] {0, 0}, quest.getFinishProgressList());
        player.setSceneLoadState(Player.SceneLoadState.LOADED);
        player.setPlayedFirstLoginCutscene(true);
        player.getSession().setPlayer(player);
        new HandlerPostEnterSceneReq().handle(player.getSession(), new byte[0],
                PostEnterSceneReq.getDefaultInstance().toByteArray());
        drain();
        assertArrayEquals(new int[] {1, 0}, quest.getFinishProgressList());
        player.setSceneLoadState(Player.SceneLoadState.LOADING);
        event(type, 5);
        assertArrayEquals(new int[] {0, 0}, quest.getFinishProgressList());
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, stored(quest).getState());
    }

    @Test
    void unknownAndTruncatedParametersCannotDefaultToSuccess() throws Exception {
        var quest = active(1100509);
        for (String type : List.of("ITEM_NUM_LESS", "QUEST_GLOBAL_VAR_EQUAL", "PRESENT_AT_SPECIFIC_SCENE")) {
            for (String args : List.of("[]", "[0,0]", "[-1,0]")) {
                var rule = gson.fromJson("{type:'QUEST_CONTENT_" + type + "',param:" + args + "}",
                        QuestData.QuestContentCondition.class);
                assertNotNull(rule.getType());
                assertFalse(player.getServer().getQuestSystem().triggerContent(quest, rule, ""));
            }
        }
    }
}
