package emu.grasscutter.server.packet.recv;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MaterialDeleteReturnTypeOuterClass.MaterialDeleteReturnType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeMaterialDeleteReturnReqOuterClass.TakeMaterialDeleteReturnReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketTakeMaterialDeleteReturnRsp;

// This server has no pending material returns. A valid bag or seed query grants nothing.
@Opcodes(PacketOpcodes.TakeMaterialDeleteReturnReq)
public class HandlerTakeMaterialDeleteReturnReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = TakeMaterialDeleteReturnReq.parseFrom(payload);
        MaterialDeleteReturnType type = req.getType();

        var player = session.getPlayer();
        Grasscutter.getLogger()
                .debug(
                        "TakeMaterialDeleteReturnReq from uid {} - type {} ({})",
                        player != null ? player.getUid() : "an unlogged session",
                        type,
                        req.getTypeValue());

        session.send(
                new PacketTakeMaterialDeleteReturnRsp(
                        type == MaterialDeleteReturnType.UNRECOGNIZED
                                ? Retcode.RET_FAIL
                                : Retcode.RET_SUCC));
    }
}
