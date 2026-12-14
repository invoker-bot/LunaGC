package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetAllUnlockNameCardRspOuterClass.GetAllUnlockNameCardRsp;

public class PacketGetAllUnlockNameCardRsp extends BasePacket {

    public PacketGetAllUnlockNameCardRsp(Player player) {
        super(PacketOpcodes.GetAllUnlockNameCardRsp);

        var proto = GetAllUnlockNameCardRsp.newBuilder();
        var cards = player.getNameCardList();
        if (cards != null) {
            proto.addAllNameCardList(cards.stream().filter(id -> id != null && id > 0).sorted().toList());
        }
        setData(proto);
    }
}
