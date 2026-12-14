package emu.grasscutter.server.packet.recv;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.UnlockTransPointReqOuterClass.UnlockTransPointReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketUnlockTransPointRsp;

@Opcodes(PacketOpcodes.UnlockTransPointReq)
public class HandlerUnlockTransPointReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        UnlockTransPointReq req = UnlockTransPointReq.parseFrom(payload);
        var player = session.getPlayer();
        var result = player == null ? Retcode.RET_FAIL
                : player.getProgressManager().activateTransPoint(req.getSceneId(), req.getPointId());
        // 7.1 only consumes the notify. 7.2 also waits for the interaction reply.
        if (BuildConfig.VERSION.equals("7.2.0")) session.send(new PacketUnlockTransPointRsp(result));
    }
}
