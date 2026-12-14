package emu.grasscutter.game.chat;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.game.GameServer;

public interface ChatSystemHandler {
    GameServer getServer();

    void sendPrivateMessage(Player player, int targetUid, String message);

    void sendPrivateMessage(Player player, int targetUid, int emote);

    void sendTeamMessage(Player player, int channel, String message);

    void sendTeamMessage(Player player, int channel, int icon);

    void sendPrivateMessageFromServer(int targetUid, String message);

    void sendPrivateMessageFromServer(int targetUid, int emote);

    void handlePullPrivateChatReq(Player player, int targetUid);

    default void handlePullPrivateChatReq(Player player, int targetUid, int before, int count) {
        handlePullPrivateChatReq(player, targetUid);
    }

    void clearHistoryOnLogout(Player player);

    void handlePullRecentChatReq(Player player);

    default void handlePullRecentChatReq(Player player, int before, int count) {
        handlePullRecentChatReq(player);
    }
}
