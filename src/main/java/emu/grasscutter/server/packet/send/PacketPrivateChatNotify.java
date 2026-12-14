package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import emu.grasscutter.net.proto.PrivateChatNotifyOuterClass.PrivateChatNotify;

public class PacketPrivateChatNotify extends BasePacket {
    private final ChatInfo info;

    public static ChatInfo.Builder message(int senderId, int recvId) {
        return ChatInfo.newBuilder()
                .setTime((int) (System.currentTimeMillis() / 1000))
                .setUid(senderId)
                .setToUid(recvId);
    }

    public PacketPrivateChatNotify(int senderId, int recvId, String message) {
        this(message(senderId, recvId).setText(message).build());
    }

    public PacketPrivateChatNotify(int senderId, int recvId, int emote) {
        this(message(senderId, recvId).setIcon(emote).build());
    }

    public PacketPrivateChatNotify(ChatInfo info) {
        super(PacketOpcodes.PrivateChatNotify);
        this.info = info;
        setData(PrivateChatNotify.newBuilder().setChatInfo(info));
    }

    public ChatInfo getChatInfo() {
        return info;
    }
}
