package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.dungeons.DungeonHandbook;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.*;
import java.time.Instant;

public class PacketGetDailyDungeonEntryInfoRsp extends BasePacket {

    public PacketGetDailyDungeonEntryInfoRsp(Integer sceneID) {
        this(null, sceneID);
    }

    public PacketGetDailyDungeonEntryInfoRsp(Player player, Integer sceneID) {
        super(PacketOpcodes.GetDailyDungeonEntryInfoRsp);
        this.setData(GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp.newBuilder()
                .addAllDailyDungeonInfoList(DungeonHandbook.entries(player, sceneID == null ? 3 : sceneID, Instant.now()))
                .build());
    }
}
