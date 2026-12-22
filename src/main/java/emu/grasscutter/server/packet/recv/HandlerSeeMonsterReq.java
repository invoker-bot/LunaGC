package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AddSeenMonsterNotifyOuterClass.AddSeenMonsterNotify;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SeeMonsterReqOuterClass.SeeMonsterReq;
import emu.grasscutter.net.proto.SeeMonsterRspOuterClass.SeeMonsterRsp;
import emu.grasscutter.server.game.GameSession;

@Opcodes(value = PacketOpcodes.SeeMonsterReq, disabled = PacketOpcodes.SeeMonsterRsp <= 0)
public final class HandlerSeeMonsterReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        int id = 0;
        try {
            if (payload != null) id = SeeMonsterReq.parseFrom(payload).getMonsterId();
        } catch (InvalidProtocolBufferException malformed) {
            // A malformed observation still gets a terminal reply.
        }
        var player = session.getPlayer();
        var scene = player.getScene();
        int result = Retcode.RET_MONSTER_NOT_EXIST_VALUE;
        if (scene != null && scene.hasVisibleMonster(player, id)) {
            if (player.getCodex().recordSighting(id)) {
                var delta = new BasePacket(PacketOpcodes.AddSeenMonsterNotify);
                delta.setData(AddSeenMonsterNotify.newBuilder().addMonsterIdList(id).build());
                session.send(delta);
            }
            result = Retcode.RET_SUCC_VALUE;
        }
        var reply = new BasePacket(PacketOpcodes.SeeMonsterRsp, sequence);
        reply.setData(SeeMonsterRsp.newBuilder().setRetcode(result).build());
        session.send(reply);
    }
}
