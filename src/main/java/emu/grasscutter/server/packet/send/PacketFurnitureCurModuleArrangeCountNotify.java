package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.home.HomeLayout;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureCurModuleArrangeCountNotifyOuterClass;
import emu.grasscutter.net.proto.Uint32PairOuterClass.Uint32Pair;

public class PacketFurnitureCurModuleArrangeCountNotify extends BasePacket {

    public PacketFurnitureCurModuleArrangeCountNotify(Player player) {
        super(PacketOpcodes.FurnitureCurModuleArrangeCountNotify);

        var proto =
                FurnitureCurModuleArrangeCountNotifyOuterClass.FurnitureCurModuleArrangeCountNotify
                        .newBuilder();

        HomeLayout.current(player).arrangementCounts().forEach(
                (id, count) -> proto.addFurnitureArrangeCountList(
                        Uint32Pair.newBuilder().setKey(id).setValue(count)));

        this.setData(proto);
    }
}
