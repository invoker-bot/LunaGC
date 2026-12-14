package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetBargainDataReqOuterClass.GetBargainDataReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetBargainDataRsp;

@Opcodes(PacketOpcodes.GetBargainDataReq)
public final class HandlerGetBargainDataReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = GetBargainDataReq.parseFrom(payload);

        var bargainId = packet.getBargainId();
        var player = session.getPlayer();
        PacketGetBargainDataRsp response;
        synchronized (player.getInventory()) {
            var bargain = player.getPlayerProgress().getBargains().get(bargainId);
            if (bargain == null) response = new PacketGetBargainDataRsp(bargainId, Retcode.RET_BARGAIN_NOT_ACTIVATED);
            else if (bargain.isFinished()) response = new PacketGetBargainDataRsp(bargainId, Retcode.RET_BARGAIN_FINISHED);
            else response = new PacketGetBargainDataRsp(bargain);
        }
        session.send(response);
    }
}
