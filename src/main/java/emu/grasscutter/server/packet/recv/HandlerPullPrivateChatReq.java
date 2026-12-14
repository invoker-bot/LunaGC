package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PullPrivateChatReqOuterClass.PullPrivateChatReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketPullPrivateChatRsp;
import java.util.List;

@Opcodes(PacketOpcodes.PullPrivateChatReq)
public class HandlerPullPrivateChatReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        PullPrivateChatReq req = PullPrivateChatReq.parseFrom(payload);

        var chat = session.getServer().getChatSystem();
        if (chat == null) session.send(new PacketPullPrivateChatRsp(List.of()));
        else chat.handlePullPrivateChatReq(
                session.getPlayer(), req.getTargetUid(), req.getFromSequence(), req.getPullNum());
    }
}
