package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.GetSceneStateIdsRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetSceneStateIdsReq)
public final class HandlerGetSceneStateIdsReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = new BasePacket(PacketOpcodes.GetSceneStateIdsRsp,
                header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        var reply = GetSceneStateIdsRsp.newBuilder();
        // Neither of the two state lists is authored here. Never substitute unrelated scene points.
        if (payload == null || payload.length != 0 || session.getPlayer().getSceneId() <= 0)
            reply.setRetcode(Retcode.RET_FAIL_VALUE);
        packet.setData(reply);
        session.send(packet);
    }
}
