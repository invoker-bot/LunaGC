package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.FrameSyncRejoinRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.FrameSyncRejoinReq)
public final class HandlerFrameSyncRejoinReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = new BasePacket(PacketOpcodes.FrameSyncRejoinRsp,
                header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        // Acknowledgement only. There is no frame-synchronised match to send a snapshot for.
        var reply = FrameSyncRejoinRsp.newBuilder();
        if (payload == null || payload.length != 0 || session.getPlayer().getSceneId() <= 0)
            reply.setRetcode(Retcode.RET_FAIL_VALUE);
        packet.setData(reply);
        session.send(packet);
    }
}
