package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.PathfindingEnterSceneReqOuterClass.PathfindingEnterSceneReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketPathfindingEnterSceneRsp;

@Opcodes(PacketOpcodes.PathfindingEnterSceneReq)
public class HandlerPathfindingEnterSceneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var sequence = PacketHead.parseFrom(header).getClientSequenceId();
        var sceneId = PathfindingEnterSceneReq.parseFrom(payload).getSceneId();
        var result = sceneId > 0 && sceneId == session.getPlayer().getSceneId()
                ? Retcode.RET_SUCC : Retcode.RET_ENTER_SCENE_FAIL;
        session.send(new PacketPathfindingEnterSceneRsp(sequence, result));
    }
}
