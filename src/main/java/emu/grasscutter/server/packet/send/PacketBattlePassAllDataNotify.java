package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;

public class PacketBattlePassAllDataNotify extends BasePacket {
    public PacketBattlePassAllDataNotify(Player player) {
        super(PacketOpcodes.BattlePassAllDataNotify);

        var proto = BattlePassAllDataNotify.newBuilder();

        var manager = player.getBattlePassManager();
        synchronized (manager) {
            proto.setHaveCurSchedule(true).setCurSchedule(manager.getScheduleProto());
            for (var data : GameData.getBattlePassMissionDataMap().values()) {
                if (!data.isValidRefreshType()) continue;
                var mission = manager.getMissions().get(data.getId());
                proto.addMissionList(mission == null || mission.getId() != data.getId()
                        ? data.toProto() : mission.toProto());
            }
        }

        setData(proto.build());
    }
}
