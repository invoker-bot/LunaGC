package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.WorldDataSystem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetInvestigationMonsterRspOuterClass;
import java.util.LinkedHashSet;
import java.util.List;

public class PacketGetInvestigationMonsterRsp extends BasePacket {

    public PacketGetInvestigationMonsterRsp(
            Player player, WorldDataSystem worldDataManager, List<Integer> cities, boolean forMark) {

        super(PacketOpcodes.GetInvestigationMonsterRsp);

        var resp = GetInvestigationMonsterRspOuterClass.GetInvestigationMonsterRsp.newBuilder()
                .setIsForMark(forMark);

        for (int cityId : new LinkedHashSet<>(cities)) {
            resp.addAllMonsterList(worldDataManager.getInvestigationMonstersByCityId(player, cityId));
        }

        this.setData(resp.build());
    }
}
