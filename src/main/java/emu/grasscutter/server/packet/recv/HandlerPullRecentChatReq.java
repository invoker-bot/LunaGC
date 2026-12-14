package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PullRecentChatReqOuterClass.PullRecentChatReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketPullRecentChatRsp;
import java.util.List;

@Opcodes(PacketOpcodes.PullRecentChatReq)
public class HandlerPullRecentChatReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var request = PullRecentChatReq.parseFrom(payload);
        var chat = session.getServer().getChatSystem();
        if (chat == null) session.send(new PacketPullRecentChatRsp(List.of()));
        else chat.handlePullRecentChatReq(session.getPlayer(), request.getBeginSequence(), request.getPullNum());
    }
}
