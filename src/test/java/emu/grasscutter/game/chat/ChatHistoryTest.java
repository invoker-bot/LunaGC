package emu.grasscutter.game.chat;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.GameConstants;
import emu.grasscutter.config.ConfigContainer;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatHistoryTest {
    @Test
    void defaultGreetingMatchesTheCompiledClientProfile() {
        var defaults = new ConfigContainer.JoinOptions();
        assertEquals("Welcome to LunaGC " + BuildConfig.VERSION, defaults.welcomeMessage);
        assertEquals(defaults.welcomeMessage, defaults.welcomeMail.title);
    }

    @Test
    void legacyMailTitleDoesNotRewriteSavedOrCustomText() {
        var mail = new ConfigContainer.JoinOptions.Mail();
        mail.title = "Welcome to LunaGC 6.6.0";
        assertEquals("Welcome to LunaGC " + BuildConfig.VERSION, mail.getTitle());
        assertEquals("Welcome to LunaGC 6.6.0", mail.title);
        mail.title = "Welcome to LunaGC 6.6.0 archive";
        assertEquals(mail.title, mail.getTitle());
        mail.title = null;
        assertNull(mail.getTitle());
    }

    @Test
    void recentPagesHaveOneHeadPerConversationEvenWhenMessagesShareTheSameSecond() {
        var history = new ChatHistory();
        var sample = ChatInfo.newBuilder().setTime(10).setToUid(10001);
        int console = GameConstants.SERVER_CONSOLE_UID;
        history.append(10002, sample.setUid(10002).setText("older").build());
        var server = history.append(console, sample.setUid(console).setText("notice").build());
        var b = history.append(10003, sample.setUid(10003).setText("other").build());
        var a = history.append(10002, sample.setUid(10002).setText("new").build());
        assertEquals(List.of(b, a), history.recent(10001, 0, 2));
        assertEquals(List.of(server), history.recent(10001, b.getSequence(), 2));
        assertEquals(List.of(server, b, a), history.recent(10001, 0, -1));
        assertEquals(2, history.messages(10002, 0, -1).size());
        assertTrue(history.messages(10002, 1, 20).isEmpty());
    }
}
