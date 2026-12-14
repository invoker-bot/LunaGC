package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.ToTheMoonEnterSceneReqOuterClass.ToTheMoonEnterSceneReq;
import emu.grasscutter.net.proto.ToTheMoonEnterSceneRspOuterClass.ToTheMoonEnterSceneRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ToTheMoonEnterSceneReq)
public class HandlerToTheMoonEnterSceneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var sequence = PacketHead.parseFrom(header).getClientSequenceId();
        var sceneId = ToTheMoonEnterSceneReq.parseFrom(payload).getSceneId();
        var result = sceneId > 0 && sceneId == session.getPlayer().getSceneId()
                ? Retcode.RET_SUCC : Retcode.RET_ENTER_SCENE_FAIL;
        var packet = new BasePacket(PacketOpcodes.ToTheMoonEnterSceneRsp, sequence);
        packet.setData(ToTheMoonEnterSceneRsp.newBuilder().setRetcode(result.getNumber()));
        session.send(packet);
    }
}
