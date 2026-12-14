package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;

public final class PacketBeyondHandbookDataNotify extends BasePacket {
    public PacketBeyondHandbookDataNotify(Player player) {
        super(PacketOpcodes.BeyondHandbookDataNotify);
        setData(player.getBeyondProgress().toProto());
    }
}
