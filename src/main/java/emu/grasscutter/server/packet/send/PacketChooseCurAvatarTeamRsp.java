package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ChooseCurAvatarTeamRspOuterClass.ChooseCurAvatarTeamRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketChooseCurAvatarTeamRsp extends BasePacket {

    public PacketChooseCurAvatarTeamRsp(int teamId) {
        this(teamId, Retcode.RET_SUCC);
    }

    public PacketChooseCurAvatarTeamRsp(int teamId, Retcode result) {
        super(PacketOpcodes.ChooseCurAvatarTeamRsp);

        ChooseCurAvatarTeamRsp proto =
                ChooseCurAvatarTeamRsp.newBuilder().setCurTeamId(teamId).setRetcode(result.getNumber()).build();

        this.setData(proto);
    }
}
