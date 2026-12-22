package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.GetMapMarkTipsRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetMapMarkTipsReq)
public final class HandlerGetMapMarkTipsReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = new BasePacket(PacketOpcodes.GetMapMarkTipsRsp,
                header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        var reply = GetMapMarkTipsRsp.newBuilder();
        if (payload == null || payload.length != 0 || session.getPlayer().getSceneId() <= 0)
            reply.setRetcode(Retcode.RET_FAIL_VALUE);
        packet.setData(reply);
        session.send(packet);
    }
}
