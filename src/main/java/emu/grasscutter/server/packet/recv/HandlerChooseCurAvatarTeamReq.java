package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ChooseCurAvatarTeamReqOuterClass.ChooseCurAvatarTeamReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketChooseCurAvatarTeamRsp;

@Opcodes(PacketOpcodes.ChooseCurAvatarTeamReq)
public class HandlerChooseCurAvatarTeamReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        ChooseCurAvatarTeamReq req = ChooseCurAvatarTeamReq.parseFrom(payload);

        var manager = session.getPlayer().getTeamManager();
        var result = manager.trySetCurrentTeam(req.getTeamId());
        if (result != Retcode.RET_SUCC) {
            session.send(new PacketChooseCurAvatarTeamRsp(manager.getCurrentTeamId(), result));
        }
    }
}
