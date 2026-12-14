package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;

public final class PacketBeyondHandbookDataNotify extends BasePacket {
    public PacketBeyondHandbookDataNotify(Player player) {
        // The 7.1 profile calls its grouped handbook packet WorldWatcherAllDataNotify.
        super(PacketOpcodes.BeyondHandbookDataNotify > 0
                ? PacketOpcodes.BeyondHandbookDataNotify
                : PacketOpcodes.WorldWatcherAllDataNotify);
        setData(player.getBeyondProgress().toProto());
    }
}
