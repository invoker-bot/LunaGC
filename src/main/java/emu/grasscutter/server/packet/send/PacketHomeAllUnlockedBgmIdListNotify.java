package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.HomeAllUnlockedBgmIdListNotifyOuterClass;

public class PacketHomeAllUnlockedBgmIdListNotify extends BasePacket {
    public PacketHomeAllUnlockedBgmIdListNotify(Player player) {
        super(PacketOpcodes.HomeAllUnlockedBgmIdListNotify);

        var notify = HomeAllUnlockedBgmIdListNotifyOuterClass.HomeAllUnlockedBgmIdListNotify.newBuilder();
        var home = player.getHome();
        if (home != null && home.getOwnerUid() == player.getUid() && home.getUnlockedHomeBgmList() != null) {
            notify.addAllAllUnlockedBgmIdList(home.getUnlockedHomeBgmList().stream()
                    .filter(java.util.Objects::nonNull).sorted().toList());
        }
        setData(notify);
    }
}
