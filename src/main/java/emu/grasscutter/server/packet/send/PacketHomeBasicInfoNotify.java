package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.home.HomeLayout;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeBasicInfoNotifyOuterClass.HomeBasicInfoNotify;
import emu.grasscutter.net.proto.HomeBasicInfoOuterClass.HomeBasicInfo;
import java.util.Objects;

public class PacketHomeBasicInfoNotify extends BasePacket {
    public PacketHomeBasicInfoNotify(Player player, boolean editMode) {
        super(PacketOpcodes.HomeBasicInfoNotify);

        var proto = HomeBasicInfoNotify.newBuilder();
        var world = player.getCurHomeWorld();
        var owner = world == null ? player : world.getHost();
        var home = world == null ? player.getHome() : world.getHome();
        if (owner != null && home != null && home.getOwnerUid() == owner.getUid()) {
            var layout = HomeLayout.current(owner);
            if (layout.moduleId() > 0) {
                proto.setBasicInfo(HomeBasicInfo.newBuilder()
                        .setCurModuleId(layout.moduleId())
                        .setCurRoomSceneId(layout.roomSceneId())
                        .setIsInEditMode(editMode)
                        .setHomeOwnerUid(owner.getUid())
                        .setExp(home.getExp())
                        .setLevel(home.getLevel())
                        .setOwnerNickName(Objects.requireNonNullElse(owner.getNickname(), "")));
            }
        }
        setData(proto);
    }
}
