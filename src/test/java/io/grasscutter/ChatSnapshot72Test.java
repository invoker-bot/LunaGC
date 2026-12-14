package io.grasscutter;

import static emu.grasscutter.config.Configuration.GAME_INFO;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.GameConstants;
import emu.grasscutter.game.chat.ChatSystem;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import emu.grasscutter.net.proto.GetChatEmojiCollectionRspOuterClass.GetChatEmojiCollectionRsp;
import emu.grasscutter.net.proto.PrivateChatNotifyOuterClass.PrivateChatNotify;
import emu.grasscutter.net.proto.PullPrivateChatReqOuterClass.PullPrivateChatReq;
import emu.grasscutter.net.proto.PullPrivateChatRspOuterClass.PullPrivateChatRsp;
import emu.grasscutter.net.proto.PullRecentChatReqOuterClass.PullRecentChatReq;
import emu.grasscutter.net.proto.PullRecentChatRspOuterClass.PullRecentChatRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.recv.*;
import java.util.*;
import org.junit.jupiter.api.*;

class ChatSnapshot72Test extends QuestTestFixture {
    private ChatSystem chat;

    @BeforeEach
    void chatFixture() throws Exception {
        var options = GAME_INFO.joinOptions;
        replaceField(options.getClass(), options, "welcomeEmotes", null);
        replaceField(options.getClass(), options, "welcomeMessage", "");
        player.getSession().setPlayer(player);
        replaceField(GameServer.class, player.server, "players", Map.of(player.getUid(), player));
        chat = new ChatSystem(player.server);
        player.server.setChatSystem(chat);
    }

    private List<ChatInfo> recent(int before, int count) throws Exception {
        player.packets.clear();
        var req = PullRecentChatReq.newBuilder().setBeginSequence(before).setPullNum(count).build();
        new HandlerPullRecentChatReq().handle(player.getSession(), new byte[0], req.toByteArray());
        assertEquals(1, player.packets.size());
        assertEquals(PacketOpcodes.PullRecentChatRsp, player.packets.get(0).getOpcode());
        return PullRecentChatRsp.parseFrom(player.packets.get(0).getData()).getChatInfoList();
    }

    private List<ChatInfo> history(int peer, int before, int count) throws Exception {
        player.packets.clear();
        var req = PullPrivateChatReq.newBuilder().setTargetUid(peer).setFromSequence(before)
                .setPullNum(count).build();
        new HandlerPullPrivateChatReq().handle(player.getSession(), new byte[0], req.toByteArray());
        assertEquals(1, player.packets.size());
        assertEquals(PacketOpcodes.PullPrivateChatRsp, player.packets.get(0).getOpcode());
        return PullPrivateChatRsp.parseFrom(player.packets.get(0).getData()).getChatInfoList();
    }

    @Test
    void noWelcomeConfiguredStillReturnsAnEmptyReplyEveryTime() throws Exception {
        assertTrue(recent(0, 20).isEmpty());
        assertTrue(recent(0, 20).isEmpty());
        assertTrue(history(90001, 0, 20).isEmpty());
    }

    @Test
    void disabledChatHandlersAndOtherPlayersDoNotExposeSessionHistory() throws Exception {
        var other = new TestPlayer();
        other.setUid(10002);
        replaceField(GameServer.class, player.server, "players",
                Map.of(player.getUid(), player, other.getUid(), other));
        chat.sendPrivateMessageFromServer(other.getUid(), "only second account");
        assertTrue(recent(0, 20).isEmpty());
        assertTrue(history(GameConstants.SERVER_CONSOLE_UID, 0, 20).isEmpty());
        chat.handlePullRecentChatReq(other);
        var last = PullRecentChatRsp.parseFrom(other.packets.get(other.packets.size() - 1).getData());
        assertEquals("only second account", last.getChatInfo(0).getText());
        player.server.setChatSystem(null);
        assertTrue(recent(0, 20).isEmpty());
        assertTrue(history(GameConstants.SERVER_CONSOLE_UID, 0, 20).isEmpty());
    }

    @Test
    void welcomeAppearsOnceInHistoryWithoutExtraPrivatePushOnRefresh() throws Exception {
        GAME_INFO.joinOptions.welcomeEmotes = new int[] {1002};
        GAME_INFO.joinOptions.welcomeMessage = "Hello";
        var last = recent(0, 20);
        assertEquals(1, last.size());
        assertEquals("Hello", last.get(0).getText());
        assertEquals(last, recent(0, 20));
        var full = history(GameConstants.SERVER_CONSOLE_UID, 0, 20);
        assertEquals(2, full.size());
        assertEquals(1002, full.get(0).getIcon());
        assertEquals(last.get(0), full.get(1));
    }

    @Test
    void storedLegacyGreetingIsRenderedWithTheRunningVersion() throws Exception {
        GAME_INFO.joinOptions.welcomeMessage = "Welcome to LunaGC 6.6.0";
        assertEquals("Welcome to LunaGC " + BuildConfig.VERSION, recent(0, 20).get(0).getText());
        assertEquals("Welcome to LunaGC 6.6.0", GAME_INFO.joinOptions.welcomeMessage);
    }

    @Test
    void customGreetingsThatMentionAnOldVersionRemainUnchanged() throws Exception {
        GAME_INFO.joinOptions.welcomeMessage = "Welcome to LunaGC 6.6.0 archive";
        assertEquals(GAME_INFO.joinOptions.welcomeMessage, recent(0, 20).get(0).getText());
    }

    @Test
    void privatePagesDoNotDuplicateTheCursorOrLeakMessagesFromOtherPeers() throws Exception {
        int server = GameConstants.SERVER_CONSOLE_UID;
        for (int i = 0; i < 6; i++) chat.sendPrivateMessageFromServer(player.getUid(), "line " + i);
        var pushed = PrivateChatNotify.parseFrom(player.packets.get(5).getData()).getChatInfo();
        var latest = history(server, 0, 2);
        assertEquals(List.of("line 4", "line 5"), latest.stream().map(ChatInfo::getText).toList());
        assertEquals(pushed, latest.get(1));
        var earlier = history(server, latest.get(0).getSequence(), 2);
        assertEquals(List.of("line 2", "line 3"), earlier.stream().map(ChatInfo::getText).toList());
        assertEquals(List.of(pushed), recent(0, 20));
        assertTrue(history(90001, 0, 20).isEmpty());
        chat.clearHistoryOnLogout(player);
        assertTrue(recent(0, 20).isEmpty());
    }

    @Test
    void absentOrInvalidLegacyEmojiIdsDoNotBreakLogin() throws Exception {
        player.setChatEmojiIdList(null);
        new HandlerGetChatEmojiCollectionReq().handle(player.getSession(), new byte[0], new byte[0]);
        var blank = GetChatEmojiCollectionRsp.parseFrom(player.packets.get(0).getData());
        assertTrue(blank.hasChatEmojiCollectionData());
        assertTrue(blank.getChatEmojiCollectionData().getEmojiIdListList().isEmpty());
        player.setChatEmojiIdList(Arrays.asList(1002, null, 1002, -1, 0, 2007));
        new HandlerGetChatEmojiCollectionReq().handle(player.getSession(), new byte[0], new byte[0]);
        var reply = GetChatEmojiCollectionRsp.parseFrom(player.packets.get(1).getData());
        assertEquals(List.of(1002, 2007), reply.getChatEmojiCollectionData().getEmojiIdListList());
        assertEquals(6, player.getChatEmojiIdList().size());
    }

    @Test
    void observedRecentRequestAndTextMessageUseThe72WireLayout() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(1556, PacketOpcodes.PullRecentChatReq);
        assertEquals(25574, PacketOpcodes.PullRecentChatRsp);
        assertEquals(9281, PacketOpcodes.PullPrivateChatReq);
        assertEquals(29757, PacketOpcodes.PullPrivateChatRsp);
        assertEquals(27745, PacketOpcodes.GetChatEmojiCollectionReq);
        assertEquals(9375, PacketOpcodes.GetChatEmojiCollectionRsp);
        assertEquals(20, PullRecentChatReq.parseFrom(new byte[] {104, 20}).getPullNum());
        chat.sendPrivateMessageFromServer(player.getUid(), "status");
        var head = recent(0, 20).get(0);
        var fields = UnknownFieldSet.parseFrom(head.toByteArray());
        assertEquals(List.of((long) player.getUid()), fields.getField(6).getVarintList());
        assertEquals(List.of(1L), fields.getField(15).getVarintList());
        assertEquals("status", fields.getField(630).getLengthDelimitedList().get(0).toStringUtf8());
        assertTrue(fields.asMap().keySet().stream().noneMatch(n -> n >= 50000));
    }
}
