package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetUpAvatarTeamReqOuterClass.SetUpAvatarTeamReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetUpAvatarTeamRsp;

@Opcodes(PacketOpcodes.SetUpAvatarTeamReq)
public class HandlerSetUpAvatarTeamReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SetUpAvatarTeamReq req = SetUpAvatarTeamReq.parseFrom(payload);

        int teamId = (req.getTeamId() ^ 63709) - 19529;
        long curAvatarGuid = req.getCurAvatarGuid() == 0 ? 0 : (req.getCurAvatarGuid() ^ 1583L) - 41090L;
        var result = session.getPlayer().getTeamManager()
                .trySetupAvatarTeam(teamId, req.getAvatarTeamGuidListList(), curAvatarGuid);
        if (result != Retcode.RET_SUCC) {
            session.send(new PacketSetUpAvatarTeamRsp(teamId, result));
        }
    }
}
