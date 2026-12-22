package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AllSeenMonsterNotifyOuterClass.AllSeenMonsterNotify;

public final class PacketAllSeenMonsterNotify extends BasePacket {
    public PacketAllSeenMonsterNotify(Player player) {
        super(PacketOpcodes.AllSeenMonsterNotify);
        setData(AllSeenMonsterNotify.newBuilder()
                .addAllMonsterIdList(player.getCodex().seenMonsterSnapshot()).build());
    }
}
