package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.home.HomeLayout;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeComfortInfoNotifyOuterClass.HomeComfortInfoNotify;
import emu.grasscutter.net.proto.HomeModuleComfortInfoOuterClass.HomeModuleComfortInfo;

public class PacketHomeComfortInfoNotify extends BasePacket {
    public PacketHomeComfortInfoNotify(Player player) {
        super(PacketOpcodes.HomeComfortInfoNotify);

        var proto = HomeComfortInfoNotify.newBuilder();
        for (int moduleId : HomeLayout.ownedModules(player)) {
            var layout = HomeLayout.read(player, moduleId);
            proto.addModuleInfoList(HomeModuleComfortInfo.newBuilder()
                    .setModuleId(moduleId)
                    .setRoomSceneComfortValue(layout.roomComfort())
                    .addAllWorldSceneBlockComfortValueList(layout.outdoorComfort()));
        }
        setData(proto);
    }
}
