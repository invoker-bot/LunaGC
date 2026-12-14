package emu.grasscutter.game.dungeons;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo;
import emu.grasscutter.server.packet.send.PacketDungeonEntryInfoRsp;
import emu.grasscutter.utils.GameCalendar;
import java.time.Instant;
import java.util.*;

/** Resource-backed handbook catalogue. Reading it never unlocks map points or grants clears. */
public final class DungeonHandbook {
    private DungeonHandbook() {}

    /** Resolve rotations at the same 04:00 China reset as the other daily systems. */
    public static List<Integer> dungeons(PointData point, Instant now) {
        if (point == null) return List.of();
        var ids = new LinkedHashSet<Integer>();
        var rotations = point.getDungeonRandomList();
        if (rotations != null && rotations.length > 0) {
            int day = GameCalendar.resetDay(now).getDayOfWeek().getValue() % 7 + 1;
            for (int rotationId : rotations) {
                var rotation = GameData.getDailyDungeonDataMap().get(rotationId);
                var today = rotation == null ? null : rotation.getDungeonsByDay(day);
                if (today != null) for (int id : today) ids.add(id);
            }
        } else {
            var fixed = point.getDungeonIds();
            if (fixed != null) for (int id : fixed) ids.add(id);
        }
        // Rotation IDs and missing resources are not playable dungeon IDs.
        return ids.stream().filter(id -> id > 0 && GameData.getDungeonDataMap().containsKey(id)).toList();
    }

    /** The portal and the handbook must agree even before the first difficulty is unlocked. */
    public static int recommended(Collection<Integer> ids, int level) {
        var byRank = Comparator.comparingInt(DungeonData::getLimitLevel)
                .thenComparingInt(DungeonData::getShowLevel).thenComparingInt(DungeonData::getId);
        var candidates = ids.stream().map(id -> GameData.getDungeonDataMap().get(id))
                .filter(Objects::nonNull).sorted(byRank).toList();
        if (candidates.isEmpty()) return 0;
        return candidates.stream().filter(data -> data.getLimitLevel() <= level)
                .max(byRank).orElse(candidates.get(0)).getId();
    }

    public static List<DailyDungeonEntryInfo> entries(Player player, int sceneId, Instant now) {
        int scene = sceneId == 0 ? 3 : sceneId;
        int level = player == null ? 1 : player.getLevel();
        var result = new ArrayList<DailyDungeonEntryInfo>();
        var rows = GameData.getDungeonEntryDataMap().values().stream()
                .filter(row -> row != null && row.isShowInAdvHandbook() && row.getSceneId() == scene)
                .sorted(Comparator.comparingInt(DungeonEntryData::getId)).toList();
        for (var row : rows) {
            var point = GameData.getScenePointEntryById(scene, row.getDungeonEntryId());
            var ids = dungeons(point == null ? null : point.getPointData(), now);
            if (ids.isEmpty()) continue;
            int recommended = recommended(ids, level);
            var ordered = new ArrayList<Integer>();
            ordered.add(recommended);
            ids.stream().filter(id -> id != recommended).forEach(ordered::add);
            result.add(DailyDungeonEntryInfo.newBuilder()
                    .setDungeonEntryId(row.getDungeonEntryId())
                    .setDungeonEntryConfigId(row.getId())
                    .setRecommendDungeonId(recommended)
                    .setRecommendDungeonEntryInfo(PacketDungeonEntryInfoRsp.buildEntryInfo(recommended, player))
                    .addAllHaoiogcmaim(ordered)
                    // Quick-open and the two unidentified native flags stay false. Map, rank and
                    // quest locks remain authoritative; listing a domain does not open it.
                    .build());
        }
        return result;
    }
}
