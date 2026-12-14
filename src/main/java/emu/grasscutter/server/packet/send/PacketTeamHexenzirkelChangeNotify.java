package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.TeamHexenzirkelChangeNotifyOuterClass.TeamHexenzirkelChangeNotify;

public final class PacketTeamHexenzirkelChangeNotify extends BasePacket {

    public PacketTeamHexenzirkelChangeNotify(int hexenzirkelCount) {
        super(PacketOpcodes.TeamHexenzirkelChangeNotify);
        // Even the zero state needs an explicit nested message to clear the previous party.
        var info = TeamHexenzirkelChangeNotify.TeamInfo.newBuilder()
                .setLevel(Math.max(0, hexenzirkelCount));
        setData(TeamHexenzirkelChangeNotify.newBuilder().setInfo(info));
    }
}
