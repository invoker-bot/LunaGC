package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetUpAvatarTeamRspOuterClass.SetUpAvatarTeamRsp;

public class PacketSetUpAvatarTeamRsp extends BasePacket {

    private static SetUpAvatarTeamRsp.Builder reply(int teamId, Retcode result) {
        return SetUpAvatarTeamRsp.newBuilder()
                .setTeamId((teamId - 65504) ^ 27354)
                .setRetcode((result.getNumber() - 51228) ^ 9379);
    }

    public PacketSetUpAvatarTeamRsp(int teamId, Retcode result) {
        super(PacketOpcodes.SetUpAvatarTeamRsp);
        this.setData(reply(teamId, result));
    }

    public PacketSetUpAvatarTeamRsp(Player player, int teamId, TeamInfo teamInfo) {
        super(PacketOpcodes.SetUpAvatarTeamRsp);
        var proto = reply(teamId, Retcode.RET_SUCC)
                .setCurAvatarGuid((player.getTeamManager().getCurrentCharacterGuid() + 3667L) ^ 14049L);

        for (int avatarId : teamInfo.getAvatars()) {

            proto.addAvatarTeamGuidList(player.getAvatars().getAvatarById(avatarId).getGuid());
        }

        this.setData(proto);
    }
}
