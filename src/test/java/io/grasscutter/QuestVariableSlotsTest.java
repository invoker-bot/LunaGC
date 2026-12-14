package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import dev.morphia.query.experimental.filters.Filters;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.QuestUpdateQuestVarNotifyOuterClass.QuestUpdateQuestVarNotify;
import emu.grasscutter.server.packet.send.PacketQuestUpdateQuestVarNotify;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuestVariableSlotsTest extends QuestTestFixture {
    private void batch(GameQuest quest, String... args) throws Exception {
        var exec = gson.fromJson("{type:'QUEST_EXEC_BATCH_SET_QUEST_VAR'}", QuestData.QuestExecParam.class);
        assertNotNull(exec.getType());
        assertEquals(112, exec.getType().getValue());
        player.getServer().getQuestSystem().triggerExec(quest, exec, args);
        drain();
    }

    private GameMainQuest reload(GameQuest quest) {
        var saved = store.find(GameMainQuest.class)
                .filter(Filters.eq("ownerUid", player.getUid()), Filters.eq("parentQuestId", quest.getMainQuestId()))
                .first();
        assertNotNull(saved);
        return saved;
    }

    @Test
    void unwrittenSlotsReadAsZeroAndOldValuesSurviveExpansionAndReload() throws Exception {
        var quest = active(1100509);
        var main = quest.getMainQuest();
        replaceField(GameMainQuest.class, main, "questVars", new int[] {9, 8, 7, 6, 5});
        assertEquals(0, main.getQuestVar(19));
        assertEquals(5, main.getQuestVars().length);
        main.setQuestVar(5, 24);
        main.incQuestVar(6, 2);
        main.decQuestVar(6, 1);
        main.randomQuestVar(19, 11, 12);
        main.save();
        drain();
        var saved = reload(quest);
        assertEquals(20, saved.getQuestVars().length);
        assertArrayEquals(new int[] {9, 8, 7, 6, 5, 24, 1}, Arrays.copyOf(saved.getQuestVars(), 7));
        assertEquals(11, saved.getQuestVar(19));
        assertEquals(11, saved.toProto(false).getQuestVar(19));
    }

    @Test
    void aBatchIsVisibleAsOneSnapshotAndCannotFinishAnIntermediateState() throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_QUEST_VAR_EQUAL',param:[0,1]},"
                + "{type:'QUEST_CONTENT_QUEST_VAR_EQUAL',param:[6,0]}]", "[]", "LOGIC_AND");
        batch(quest, "0,6", "1,2");
        assertArrayEquals(new int[] {1, 0}, quest.getFinishProgressList());
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
        assertEquals(2, reload(quest).getQuestVar(6));
        var packets = player.packets.stream()
                .filter(p -> p.getOpcode() == PacketOpcodes.QuestUpdateQuestVarNotify).toList();
        assertEquals(1, packets.size());
        var state = QuestUpdateQuestVarNotify.parseFrom(packets.get(0).getData());
        assertEquals(quest.getMainQuestId(), state.getParentQuestId());
        assertEquals(List.of(1, 0, 0, 0, 0, 0, 2), state.getQuestVarList());
        batch(quest, "6", "0");
        assertEquals(QuestState.QUEST_STATE_FINISHED, stored(quest).getState());
    }

    @Test
    void malformedBatchesCannotApplyTheirFirstWrite() throws Exception {
        var quest = active(1100509);
        for (var bad : List.of("1,20", "1,23040", "1,-1", "1,", "1,1", "1,no", "1")) {
            batch(quest, bad, "7,9");
        }
        batch(quest, "1,2", "7,overflow");
        batch(quest, "1", "7", "9");
        assertArrayEquals(new int[5], quest.getMainQuest().getQuestVars());
        assertTrue(player.packets.stream().noneMatch(p -> p.getOpcode() == PacketOpcodes.QuestUpdateQuestVarNotify));
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 20, 23040, Integer.MAX_VALUE})
    void invalidIndexesCannotSatisfyPredicatesOrResizeAnOldSave(int index) throws Exception {
        var quest = active(1100509);
        var main = quest.getMainQuest();
        var system = player.getServer().getQuestSystem();
        var accept = gson.fromJson("{type:'QUEST_COND_QUEST_VAR_EQUAL',param:[" + index + ",0]}",
                QuestData.QuestAcceptCondition.class);
        assertFalse(system.triggerCondition(player, quest.getQuestData(), accept, "", index, 0));
        for (String comparison : List.of("EQUAL", "GREATER", "LESS")) {
            var condition = gson.fromJson("{type:'QUEST_CONTENT_QUEST_VAR_" + comparison
                    + "',param:[" + index + ",1]}", QuestData.QuestContentCondition.class);
            assertFalse(system.triggerContent(quest, condition, "", index, 1));
        }
        assertEquals(5, main.getQuestVars().length);
    }

    @Test
    void updateUsesTheProtocolOfTheCurrentBuild() throws Exception {
        boolean current = BuildConfig.VERSION.equals("7.2.0");
        var packet = new PacketQuestUpdateQuestVarNotify(76089, 1, 0, 9);
        assertEquals(current ? 2181 : 29989, packet.getOpcode());
        var fields = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(current ? Set.of(12, 1) : Set.of(10, 15), fields.asMap().keySet());
        assertEquals(List.of(76089L), fields.getField(current ? 12 : 10).getVarintList());
        assertArrayEquals(new byte[] {1, 0, 9},
                fields.getField(current ? 1 : 15).getLengthDelimitedList().get(0).toByteArray());
    }
}
