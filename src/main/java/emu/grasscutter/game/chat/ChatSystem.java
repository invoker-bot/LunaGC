package emu.grasscutter.game.chat;

import emu.grasscutter.GameConstants;
import emu.grasscutter.command.CommandMap;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import emu.grasscutter.server.event.player.PlayerChatEvent;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.send.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

public class ChatSystem implements ChatSystemHandler {
    static final String PREFIXES = "[/!]";
    static final Pattern RE_PREFIXES = Pattern.compile(PREFIXES);
    static final Pattern RE_COMMANDS = Pattern.compile("\n" + PREFIXES);

    private final Map<Integer, ChatHistory> history = new ConcurrentHashMap<>();

    private final GameServer server;

    public ChatSystem(GameServer server) {
        this.server = server;
    }

    public GameServer getServer() {
        return server;
    }

    private boolean tryInvokeCommand(Player sender, Player target, String rawMessage) {
        if (!RE_PREFIXES.matcher(rawMessage.substring(0, 1)).matches()) return false;
        for (String line : rawMessage.substring(1).split("\n[/!]"))
            CommandMap.getInstance().invoke(sender, target, line);
        return true;
    }

    /********************
     * Chat history handling
     ********************/
    private ChatHistory historyFor(Player player) {
        return history.computeIfAbsent(player.getUid(), ignored -> new ChatHistory());
    }

    private void deliver(Player recipient, int peer, ChatInfo message) {
        var stored = historyFor(recipient).append(peer, message);
        recipient.sendPacket(new PacketPrivateChatNotify(stored));
    }

    public void clearHistoryOnLogout(Player player) {
        history.remove(player.getUid());
    }

    public void handlePullPrivateChatReq(Player player, int partnerId) {
        handlePullPrivateChatReq(player, partnerId, 0, 0);
    }

    @Override
    public void handlePullPrivateChatReq(Player player, int partnerId, int before, int count) {
        player.sendPacket(new PacketPullPrivateChatRsp(historyFor(player).messages(partnerId, before, count)));
    }

    public void handlePullRecentChatReq(Player player) {
        handlePullRecentChatReq(player, 0, 0);
    }

    @Override
    public void handlePullRecentChatReq(Player player, int before, int count) {
        player.sendPacket(new PacketPullRecentChatRsp(historyFor(player).recent(player.getUid(), before, count)));
    }

    /********************
     * Sending messages
     ********************/
    public void sendPrivateMessageFromServer(int targetUid, String message) {
        // Sanity checks.
        if (message == null || message.length() == 0) {
            return;
        }

        // Get target.
        Player target = getServer().getPlayerByUid(targetUid);
        if (target == null) {
            return;
        }

        deliver(target, GameConstants.SERVER_CONSOLE_UID,
                PacketPrivateChatNotify.message(GameConstants.SERVER_CONSOLE_UID, targetUid)
                        .setText(message).build());
    }

    public void sendPrivateMessageFromServer(int targetUid, int emote) {
        // Get target.
        Player target = getServer().getPlayerByUid(targetUid);
        if (target == null) {
            return;
        }

        deliver(target, GameConstants.SERVER_CONSOLE_UID,
                PacketPrivateChatNotify.message(GameConstants.SERVER_CONSOLE_UID, targetUid)
                        .setIcon(emote).build());
    }

    public void sendPrivateMessage(Player player, int targetUid, String message) {
        // Sanity checks.
        if (message == null || message.length() == 0) {
            return;
        }

        // Get target.
        var target = getServer().getPlayerByUid(targetUid);
        if (target == null && targetUid != GameConstants.SERVER_CONSOLE_UID) {
            return;
        }

        // Invoke the chat event.
        var event = new PlayerChatEvent(player, message, target);
        event.call();
        if (event.isCanceled()) return;

        // Fetch the new target.
        if (targetUid != GameConstants.SERVER_CONSOLE_UID) {
            targetUid = event.getTargetUid();
            if (targetUid == -1) return;
        }

        // Fetch the new message.
        message = event.getMessage();
        if (message == null || message.length() == 0) return;

        // Create chat packet.
        var info = PacketPrivateChatNotify.message(player.getUid(), targetUid).setText(message).build();
        deliver(player, targetUid, info);

        // Check if command
        var isCommand = tryInvokeCommand(player, target, message);

        if (target != null && !isCommand) {
            deliver(target, player.getUid(), info);
        }
    }

    public void sendPrivateMessage(Player player, int targetUid, int emote) {
        // Get target.
        var target = getServer().getPlayerByUid(targetUid);
        if (target == null && targetUid != GameConstants.SERVER_CONSOLE_UID) {
            return;
        }

        // Invoke the chat event.
        var event = new PlayerChatEvent(player, emote, target);
        event.call();
        if (event.isCanceled()) return;

        // Fetch the new target.
        if (targetUid != GameConstants.SERVER_CONSOLE_UID) {
            targetUid = event.getTargetUid();
            if (targetUid == -1) return;
        }
        // Fetch the new emote.
        emote = event.getMessageAsInt();
        if (emote == -1) return;

        // Create chat packet.
        var info = PacketPrivateChatNotify.message(player.getUid(), targetUid).setIcon(emote).build();
        deliver(player, targetUid, info);

        if (target != null) {
            deliver(target, player.getUid(), info);
        }
    }

    public void sendTeamMessage(Player player, int channel, String message) {
        // Sanity checks
        if (message == null || message.length() == 0) {
            return;
        }

        // Check if command
        if (this.tryInvokeCommand(player, null, message)) {
            return;
        }

        // Invoke the chat event.
        var event = new PlayerChatEvent(player, message, channel);
        event.call();
        if (event.isCanceled()) return;

        // Fetch the new message.
        message = event.getMessage();
        if (message == null || message.length() == 0) return;
        // Fetch the new channel.
        channel = event.getChannel();
        if (channel == -1) return;

        // Create and send chat packet
        player.getWorld().broadcastPacket(new PacketPlayerChatNotify(player, channel, message));
    }

    public void sendTeamMessage(Player player, int channel, int icon) {
        // Invoke the chat event.
        var event = new PlayerChatEvent(player, icon, channel);
        event.call();
        if (event.isCanceled()) return;

        // Fetch the new icon.
        icon = event.getMessageAsInt();
        if (icon == -1) return;
        // Fetch the new channel.
        channel = event.getChannel();
        if (channel == -1) return;

        // Create and send chat packet
        player.getWorld().broadcastPacket(new PacketPlayerChatNotify(player, channel, icon));
    }
}
