package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.proto.ChildQuestOuterClass.ChildQuest;
import emu.grasscutter.net.proto.FinishedParentQuestNotifyOuterClass.FinishedParentQuestNotify;
import emu.grasscutter.net.proto.FinishedParentQuestUpdateNotifyOuterClass.FinishedParentQuestUpdateNotify;
import emu.grasscutter.net.proto.ParentQuestOuterClass.ParentQuest;
import emu.grasscutter.net.proto.QuestGlobalVarNotifyOuterClass.QuestGlobalVarNotify;
import emu.grasscutter.net.proto.QuestGlobalVarOuterClass.QuestGlobalVar;
import emu.grasscutter.net.proto.QuestListNotifyOuterClass.QuestListNotify;
import emu.grasscutter.net.proto.QuestListUpdateNotifyOuterClass.QuestListUpdateNotify;
import emu.grasscutter.net.proto.QuestProgressUpdateNotifyOuterClass.QuestProgressUpdateNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetOpenStateReqOuterClass.SetOpenStateReq;
import emu.grasscutter.server.packet.send.PacketSetOpenStateRsp;
import java.util.List;
import org.junit.jupiter.api.Test;

class SceneProgressProtocolTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");

    @Test
    void guideReplyAndRejectionMatchTheClientProfile() throws Exception {
        var response = new PacketSetOpenStateRsp(38, 1);
        var raw = UnknownFieldSet.parseFrom(response.getData());
        assertEquals(List.of(38L), raw.getField(V72 ? 6 : 10).getVarintList());
        assertEquals(List.of(1L), raw.getField(V72 ? 11 : 3).getVarintList());
        var error = UnknownFieldSet.parseFrom(new PacketSetOpenStateRsp(Retcode.RET_FAIL).getData());
        assertEquals(List.of((long) Retcode.RET_FAIL_VALUE), error.getField(V72 ? 1 : 12).getVarintList());
        if (V72) {
            assertEquals(20353, PacketOpcodes.SetOpenStateReq);
            assertEquals(23367, response.getOpcode());
            assertEquals(38, SetOpenStateReq.parseFrom(new byte[] {0x58, 38, 0x70, 1}).getKey());
        }
    }

    @Test
    void progressUpdatesKeepNestedQuestIdsAndState() throws Exception {
        assumeTrue(V72);
        assertEquals(7876, PacketOpcodes.QuestListNotify);
        assertEquals(24303, PacketOpcodes.QuestListUpdateNotify);
        assertEquals(897, PacketOpcodes.FinishedParentQuestNotify);
        assertEquals(26691, PacketOpcodes.FinishedParentQuestUpdateNotify);
        assertEquals(2810, PacketOpcodes.QuestGlobalVarNotify);
        assertEquals(4955, PacketOpcodes.QuestProgressUpdateNotify);
        assertEquals(7, QuestListNotify.QUEST_LIST_FIELD_NUMBER);
        assertEquals(3, QuestListUpdateNotify.QUEST_LIST_FIELD_NUMBER);
        assertEquals(9, FinishedParentQuestNotify.PARENT_QUEST_LIST_FIELD_NUMBER);
        assertEquals(2, FinishedParentQuestUpdateNotify.PARENT_QUEST_LIST_FIELD_NUMBER);
        assertEquals(14, QuestGlobalVarNotify.VAR_LIST_FIELD_NUMBER);
        assertEquals(13, QuestGlobalVar.KEY_FIELD_NUMBER);
        assertEquals(12, QuestGlobalVar.VALUE_FIELD_NUMBER);
        assertEquals(14, QuestProgressUpdateNotify.QUEST_ID_FIELD_NUMBER);
        assertEquals(6, QuestProgressUpdateNotify.FINISH_PROGRESS_LIST_FIELD_NUMBER);
        assertEquals(10, QuestProgressUpdateNotify.FAIL_PROGRESS_LIST_FIELD_NUMBER);
        var parent = ParentQuest.newBuilder().setParentQuestId(350).setParentQuestState(1)
                .setIsFinished(true).addChildQuestList(ChildQuest.newBuilder().setQuestId(35001).setState(2));
        var fields = UnknownFieldSet.parseFrom(parent.build().toByteArray());
        assertEquals(List.of(350L), fields.getField(5).getVarintList());
        assertEquals(List.of(1L), fields.getField(1).getVarintList());
        assertEquals(List.of(1L), fields.getField(10).getVarintList());
        var child = UnknownFieldSet.parseFrom(fields.getField(12).getLengthDelimitedList().get(0));
        assertEquals(List.of(35001L), child.getField(1).getVarintList());
        assertEquals(List.of(2L), child.getField(11).getVarintList());
    }
}
