package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.MainQuestData;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AddQuestContentProgressRspOuterClass.AddQuestContentProgressRsp;
import emu.grasscutter.server.packet.recv.HandlerAddQuestContentProgressReq;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class OpeningPlotProgressTest extends QuestTestFixture {
    @Test
    void reportingServerOwnedProgressFromTheClientIsRejected() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        player.getSession().setPlayer(player);
        var handler = new HandlerAddQuestContentProgressReq();
        // QUEST_CONTENT_UNLOCK_TRANS_POINT belongs to the waypoint handler.
        handler.handle(player.getSession(), null, new byte[] {8, 1, 0x58, 23, 0x68, 6});
        drain();
        var reply = player.packets.stream()
                .filter(p -> p.getOpcode() == PacketOpcodes.AddQuestContentProgressRsp)
                .findFirst().orElseThrow();
        var response = AddQuestContentProgressRsp.parseFrom(reply.getData());
        assertEquals(23, response.getContentType());
        assertNotEquals(0, response.getRetcode());
        assertTrue(UnknownFieldSet.parseFrom(reply.getData()).hasField(9));
        assertFalse(player.getUnlockedScenePoints(3).contains(6));
    }

    @Test
    void onlyTheMatchingPlotFinishesTheBeachIntroOnce() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        for (var row : QuestFixtureResources.quests(
                Path.of("resources/ExcelBinOutput/QuestExcelConfigData.json"), Set.of(351))) {
            row.onLoad();
            GameData.getQuestDataMap().put(row.getId(), row);
        }
        var chapter = gson.fromJson(Files.readString(Path.of("resources/BinOutput/Quest/351.json")),
                MainQuestData.class);
        chapter.onLoad();
        GameData.getMainQuestDataMap().put(351, chapter);
        GameData.getBeginCondQuestMap().clear();
        player.getSession().setPlayer(player);
        var quest = active(35104);

        // Independent 7.2 tags: progress(1), content type(11), plot id(13).
        var handler = new HandlerAddQuestContentProgressReq();
        byte[] report = {8, 1, 0x58, 4, 0x68, (byte) 0xa1, (byte) 0x92, 2};
        handler.handle(player.getSession(), null, report);
        drain();
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
        report[5] = (byte) 0xa0; // 35104
        handler.handle(player.getSession(), null, report);
        drain();
        assertEquals(QuestState.QUEST_STATE_FINISHED, stored(quest).getState());
        int finish = quest.getFinishTime();
        assertTrue(finish > 0);
        handler.handle(player.getSession(), null, report);
        drain();
        assertEquals(finish, stored(quest).getFinishTime());
        assertArrayEquals(new int[] {1}, quest.getFinishProgressList());
        assertEquals(1, player.packets.stream()
                .filter(p -> p.getOpcode() == PacketOpcodes.QuestProgressUpdateNotify).count());
        assertEquals(6284, HandlerAddQuestContentProgressReq.class.getAnnotation(Opcodes.class).value());
        var replies = player.packets.stream().filter(p -> p.getOpcode() == 816).toList();
        assertEquals(3, replies.size());
        var payload = replies.get(1).getData();
        assertEquals(List.of(4L), UnknownFieldSet.parseFrom(payload).getField(3).getVarintList());
        assertEquals(0, AddQuestContentProgressRsp.parseFrom(payload).getRetcode());
    }
}
