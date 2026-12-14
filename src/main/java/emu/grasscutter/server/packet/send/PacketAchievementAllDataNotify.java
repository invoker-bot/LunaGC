package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.achievement.Achievement;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AchievementAllDataNotifyOuterClass;
import java.util.Comparator;
import java.util.Map;

public class PacketAchievementAllDataNotify extends BasePacket {
    public PacketAchievementAllDataNotify(Player player) {
        super(PacketOpcodes.AchievementAllDataNotify);

        var achievements = player.getAchievements();
        var notify =
                AchievementAllDataNotifyOuterClass.AchievementAllDataNotify.newBuilder()
                        .addAllAchievementList(
                                achievements.getAchievementList().entrySet().stream()
                                        .filter(e -> e.getKey() != null && e.getValue() != null
                                                && e.getKey() == e.getValue().getId()
                                                && !achievements.isInvalid(e.getKey()))
                                        .map(Map.Entry::getValue)
                                        .sorted(Comparator.comparingInt(Achievement::getId))
                                        .map(Achievement::toProto)
                                        .toList())
                        .addAllRewardTakenGoalIdList(achievements.getTakenGoalRewardIdList().stream()
                                .filter(id -> id != null && id > 0).distinct().sorted().toList())
                        .build();

        this.setData(notify);
    }
}
