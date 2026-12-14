package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.WorldWatchers;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.WorldWatcherAllDataNotifyOuterClass.WorldWatcherAllDataNotify;

public final class PacketWorldWatcherAllDataNotify extends BasePacket {
    public PacketWorldWatcherAllDataNotify(Player player) {
        super(PacketOpcodes.WorldWatcherAllDataNotify);
        if (PacketOpcodes.BeyondHandbookDataNotify <= 0) {
            setData(player.getBeyondProgress().toProto());
        } else {
            setData(WorldWatcherAllDataNotify.newBuilder().addAllWatcherList(WorldWatchers.snapshot(player)));
        }
    }
}
