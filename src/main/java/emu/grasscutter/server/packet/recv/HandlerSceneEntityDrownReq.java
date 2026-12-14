package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneEntityDrownReqOuterClass.SceneEntityDrownReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSceneEntityDrownRsp;

@Opcodes(PacketOpcodes.SceneEntityDrownReq)
public class HandlerSceneEntityDrownReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        int sequence = 0;
        int id;
        try {
            if (header != null) sequence = PacketHead.parseFrom(header).getClientSequenceId();
            id = payload == null ? 0 : SceneEntityDrownReq.parseFrom(payload).getEntityId();
        } catch (InvalidProtocolBufferException malformed) {
            session.send(new PacketSceneEntityDrownRsp(0, Retcode.RET_FAIL, sequence));
            return;
        }
        session.send(new PacketSceneEntityDrownRsp(id, evaluate(session, id), sequence));
    }

    private static Retcode evaluate(GameSession session, int id) {
        var player = session.getPlayer();
        if (id == 0 || player == null || player.getSession() != session) return Retcode.RET_FAIL;
        var scene = player.getScene();
        var entity = scene == null ? null : scene.getEntityById(id);
        if (entity == null) return Retcode.RET_ENTITY_NOT_EXIST;
        // A client-supplied ID alone provides no evidence of a submerged monster.
        return player.getStaminaManager().tryDrown(session, entity) ? Retcode.RET_SUCC : Retcode.RET_FAIL;
    }
}
