package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.WorldWatchers;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.WorldWatcherSnapshotOuterClass.WorldWatcherSnapshot;

public final class PacketWorldWatcherAllDataNotify extends BasePacket {
    public PacketWorldWatcherAllDataNotify(Player player) {
        super(PacketOpcodes.WorldWatcherAllDataNotify);
        setData(WorldWatcherSnapshot.newBuilder().addAllWatcherList(WorldWatchers.snapshot(player)));
    }
}
