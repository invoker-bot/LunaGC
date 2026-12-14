package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.home.HomeLayout;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PlayerHomeCompInfoNotifyOuterClass.PlayerHomeCompInfoNotify;
import emu.grasscutter.net.proto.PlayerHomeCompInfoOuterClass.PlayerHomeCompInfo;
import java.util.*;

public class PacketPlayerHomeCompInfoNotify extends BasePacket {
    public PacketPlayerHomeCompInfoNotify(Player player) {
        super(PacketOpcodes.PlayerHomeCompInfoNotify);

        var info = PlayerHomeCompInfo.newBuilder();
        var home = player.getHome();
        if (home != null && home.getOwnerUid() == player.getUid()) {
            info.addAllUnlockedModuleIdList(HomeLayout.ownedModules(player))
                    .addAllLevelupRewardGotLevelList(sorted(player.getHomeRewardedLevels()))
                    .addAllSeenModuleIdList(sorted(player.getSeenRealmList()))
                    .setFriendEnterHomeOptionValue(home.getEnterHomeOption());
        }
        setData(PlayerHomeCompInfoNotify.newBuilder().setCompInfo(info));
    }

    private static List<Integer> sorted(Set<Integer> ids) {
        return ids == null ? List.of() : ids.stream().filter(Objects::nonNull).sorted().toList();
    }
}
