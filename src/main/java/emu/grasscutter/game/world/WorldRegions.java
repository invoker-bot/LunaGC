package emu.grasscutter.game.world;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.scene.LimitRegionData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto._LimitedRegionInfoOuterClass._LimitedRegionInfo;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Resource-backed world map and boundary data shared by the three scene entry messages. */
public final class WorldRegions {
    private WorldRegions() {}

    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private static volatile Map<Integer, _LimitedRegionInfo> boundaries = Map.of();
    private static volatile Set<Integer> areaIds = Set.of();

    public static void reload() {
        boundaries = indexBoundaries(GameData.getLimitRegionDataMap().values());

        // Scene points refer to areaID1. WorldAreaData.getId() is a composite internal key.
        var ids = new TreeSet<Integer>();
        GameData.getWorldAreaDataMap().values().forEach(area -> ids.add(area.getParentArea()));
        ids.remove(0);
        areaIds = java.util.Collections.unmodifiableSet(ids);
    }

    static Map<Integer, _LimitedRegionInfo> indexBoundaries(Collection<LimitRegionData> rows) {
        var builders = new HashMap<Integer, _LimitedRegionInfo.Builder>();
        rows.stream()
                .filter(LimitRegionData::isWorldBoundary)
                .sorted(Comparator.comparingInt(LimitRegionData::getOrder)
                        .thenComparingInt(LimitRegionData::getId))
                .forEach(row -> builders
                        .computeIfAbsent(row.getSceneId(), ignored -> _LimitedRegionInfo.newBuilder())
                        .addLimitedRegionList(row.getId()));
        var index = new HashMap<Integer, _LimitedRegionInfo>();
        builders.forEach((scene, builder) -> index.put(scene, builder.build()));
        return Map.copyOf(index);
    }

    public static Set<Integer> allAreaIds() {
        return areaIds;
    }

    public static _LimitedRegionInfo forScene(int sceneId) {
        if (!V72) {
            return _LimitedRegionInfo.newBuilder().addAllLimitedRegionList(areaIds).build();
        }
        return boundaries.getOrDefault(sceneId, _LimitedRegionInfo.getDefaultInstance());
    }

    public static Set<Integer> sceneTags(Player player, int sceneId) {
        var world = player.getWorld();
        var owner = world == null || world.getHost() == null ? player : world.getHost();
        return owner.getSceneTags().getOrDefault(sceneId, Set.of());
    }
}
