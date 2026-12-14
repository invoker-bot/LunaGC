package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.GetMultistagePlayInfoRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetMultistagePlayInfoReq)
public final class HandlerGetMultistagePlayInfoReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = new BasePacket(PacketOpcodes.GetMultistagePlayInfoRsp,
                header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        var reply = GetMultistagePlayInfoRsp.newBuilder();
        // The server does not host multistage games. An absent info field clears the saved stage.
        if (payload == null || payload.length != 0 || session.getPlayer().getSceneId() <= 0)
            reply.setRetcode(Retcode.RET_FAIL_VALUE);
        packet.setData(reply);
        session.send(packet);
    }
}
