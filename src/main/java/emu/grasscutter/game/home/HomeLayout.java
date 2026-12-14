package emu.grasscutter.game.home;

import emu.grasscutter.game.player.Player;
import java.util.*;
import java.util.stream.Stream;

/** Reads saved layouts only. Both maps are keyed by the outdoor scene ID. */
public record HomeLayout(int moduleId, HomeSceneItem outdoor, HomeSceneItem room) {
    public static List<Integer> ownedModules(Player player) {
        var home = player.getHome();
        if (home == null || home.getOwnerUid() != player.getUid() || player.getRealmList() == null) {
            return List.of();
        }
        return player.getRealmList().stream()
                .filter(Objects::nonNull)
                .filter(GameHome.HOME_MODULE_IDS::contains)
                .sorted()
                .toList();
    }

    public static HomeLayout current(Player player) {
        return read(player, player.getCurrentRealmId());
    }

    public static HomeLayout read(Player owner, int moduleId) {
        if (!ownedModules(owner).contains(moduleId)) {
            return new HomeLayout(0, null, null);
        }
        var home = owner.getHome();
        int key = 2000 + moduleId;
        var outdoor = home.getSceneMap() == null ? null : home.getSceneMap().get(key);
        var room = home.getMainHouseMap() == null ? null : home.getMainHouseMap().get(key);
        return new HomeLayout(moduleId, outdoor, room);
    }

    public int roomSceneId() {
        if (room != null) return room.getSceneId();
        if (outdoor == null || outdoor.getMainHouse() == null) return 0;
        var item = outdoor.getMainHouse().getAsItem();
        return item == null ? 0 : item.getRoomSceneId();
    }

    public Stream<HomeSceneItem> scenes() {
        return Stream.of(outdoor, room).filter(Objects::nonNull);
    }

    public static Stream<HomeBlockItem> blocks(HomeSceneItem scene) {
        if (scene == null || scene.getBlockItems() == null) return Stream.empty();
        return scene.getBlockItems().values().stream()
                .filter(Objects::nonNull)
                .sorted(Comparator.comparingInt(HomeBlockItem::getBlockId));
    }

    public List<Integer> outdoorComfort() {
        return blocks(outdoor).map(HomeLayout::comfort).toList();
    }

    public int roomComfort() {
        return blocks(room).mapToInt(HomeLayout::comfort).sum();
    }

    private static int comfort(HomeBlockItem block) {
        return block.isUnlocked() ? block.calComfort() : 0;
    }

    public Map<Integer, Integer> arrangementCounts() {
        var counts = new TreeMap<Integer, Integer>();
        scenes().flatMap(HomeLayout::blocks)
                .filter(HomeBlockItem::isUnlocked)
                .forEach(block -> {
                    // Persistent scene fixtures and guest avatars do not consume furniture stock.
                    if (block.getDeployFurnitureList() != null) {
                        for (var item : block.getDeployFurnitureList()) {
                            if (item != null && item.getFurnitureId() > 0)
                                counts.merge(item.getFurnitureId(), 1, Integer::sum);
                        }
                    }
                    if (block.getDeployAnimalList() != null) {
                        for (var animal : block.getDeployAnimalList()) {
                            if (animal != null && animal.getFurnitureId() > 0)
                                counts.merge(animal.getFurnitureId(), 1, Integer::sum);
                        }
                    }
                });
        return counts;
    }
}
