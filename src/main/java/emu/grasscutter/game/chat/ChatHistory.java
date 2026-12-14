package emu.grasscutter.game.chat;

import static emu.grasscutter.config.Configuration.GAME_INFO;

import emu.grasscutter.GameConstants;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import emu.grasscutter.utils.Utils;
import java.util.*;

/** One player's session. Pushes and subsequent pulls share the same per-player sequence. */
final class ChatHistory {
    private static final int CONSOLE = GameConstants.SERVER_CONSOLE_UID;
    private final Map<Integer, List<ChatInfo>> conversations = new HashMap<>();
    private int sequence;

    synchronized ChatInfo append(int peer, ChatInfo message) {
        var stored = message.toBuilder().setSequence(++sequence).build();
        conversations.computeIfAbsent(peer, ignored -> new ArrayList<>()).add(stored);
        return stored;
    }

    synchronized List<ChatInfo> recent(int uid, int before, int count) {
        if (!conversations.containsKey(CONSOLE)) welcome(uid);
        var heads = conversations.values().stream()
                .filter(messages -> !messages.isEmpty())
                .map(messages -> messages.get(messages.size() - 1))
                .sorted((left, right) -> Integer.compareUnsigned(left.getSequence(), right.getSequence()))
                .toList();
        return page(heads, before, count);
    }

    synchronized List<ChatInfo> messages(int peer, int before, int count) {
        return page(conversations.getOrDefault(peer, List.of()), before, count);
    }

    private static List<ChatInfo> page(List<ChatInfo> messages, int before, int count) {
        // A zero cursor requests the latest page. Older pages exclude the previously seen item.
        int end = messages.size();
        while (before != 0 && end > 0
                && Integer.compareUnsigned(messages.get(end - 1).getSequence(), before) >= 0) end--;
        int size = (int) Math.min(end, count == 0 ? 20L : Integer.toUnsignedLong(count));
        return List.copyOf(messages.subList(end - size, end));
    }

    private void welcome(int uid) {
        var options = GAME_INFO.joinOptions;
        if (options == null) return;
        var info = ChatInfo.newBuilder().setUid(CONSOLE).setToUid(uid)
                .setTime((int) (System.currentTimeMillis() / 1000));
        var emotes = options.welcomeEmotes;
        if (emotes != null && emotes.length > 0) {
            int icon = emotes[Utils.randomRange(0, emotes.length - 1)];
            if (icon > 0) append(CONSOLE, info.setIcon(icon).build());
        }
        var message = options.getWelcomeMessage();
        if (message != null && !message.isEmpty()) {
            append(CONSOLE, info.setText(message).build());
        }
    }
}
