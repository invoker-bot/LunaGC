package emu.grasscutter.game.dungeons;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.ConfigContainer.GameOptions.DungeonRewardOptions;
import emu.grasscutter.data.DungeonDropCatalog;
import emu.grasscutter.data.DungeonDropReferenceCatalog;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.game.dungeons.fallback.MissingDomainFallbackManager;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.utils.Utils;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** Selects and rolls a dungeon reward table before the claim checks capacity and takes payment. */
final class DungeonDropRoller {
    private DungeonDropRoller() {}

    static List<GameItem> roll(
            DungeonData dungeonData,
            Scene scene,
            Player player,
            boolean useCondensed,
            DungeonRewardOptions options) {
        DungeonDropCatalog.reloadIfChanged();
        if (options != null && options.referenceDropTables) {
            var reference = DungeonDropReferenceCatalog.forDungeon(dungeonData);
            if (reference != null) return rollRewards(dungeonData, scene, useCondensed, reference);
        }
        // One claim uses the same configured groups for both route selection and rolling.
        var configured = GameData.getDungeonDropDataMap().get(dungeonData.getId());
        if (usesLegacyLostValleyDrops(dungeonData.getId())) {
            return rollRewards(dungeonData, scene, useCondensed, configured);
        }
        int statueDropId = dungeonData.getStatueDrop();
        boolean hasOwnTable = GameData.getDropTableDataMap().containsKey(statueDropId);
        if (!hasOwnTable) {
            if (configured != null) {
                return rollRewards(dungeonData, scene, useCondensed, configured);
            }
            var template = DungeonMaterialRewards.template(dungeonData);
            if (template != null) {
                return player.getServer().getDropSystem().handleDungeonRewardDrop(
                        template.dropId(), useCondensed, itemId -> template.itemIds().get(itemId));
            }
        }
        // A fallback domain has no statue drop of its own; borrow one that exists.
        int fallbackStatueDropId =
                hasOwnTable ? 0 : MissingDomainFallbackManager.getStatueDropOverride(dungeonData.getId());
        if (fallbackStatueDropId != 0) {
            statueDropId = fallbackStatueDropId;
        }
        Map<Integer, Integer> itemIds =
                fallbackStatueDropId == 0 ? Map.of() : DungeonRelicRewards.itemIds(dungeonData, statueDropId);
        var rewards =
                player.getServer().getDropSystem().handleDungeonRewardDrop(
                        statueDropId, useCondensed, itemId -> itemIds.getOrDefault(itemId, itemId));
        if (!rewards.isEmpty()) {
            return rewards;
        }
        Grasscutter.getLogger().debug("dungeon drop failed for {}", dungeonData.getId());
        return rollRewards(dungeonData, scene, useCondensed, configured);
    }

    private static boolean usesLegacyLostValleyDrops(int dungeonId) {
        return switch (dungeonId) {
                // The Lost Valley / Domain of Blessing: Machine Nest I-IV
            case 5125, 5126, 5127, 5128 -> true;
            default -> false;
        };
    }

    private static List<GameItem> rollRewards(
            DungeonData dungeonData, Scene scene, boolean useCondensed, List<DungeonDropEntry> dropEntries) {
        List<GameItem> rewards = new ArrayList<>();
        // If we have specific drop data for this dungeon, we use it.
        if (dropEntries != null) {

            // Roll for each drop group.
            for (var entry : dropEntries) {
                // Determine the number of drops we get for this entry.
                int start = entry.getCounts().get(0);
                int end = entry.getCounts().get(entry.getCounts().size() - 1);
                var candidateAmounts = IntStream.range(start, end + 1).boxed().collect(Collectors.toList());

                int amount = Utils.drawRandomListElement(candidateAmounts, entry.getProbabilities());

                if (useCondensed) {
                    amount += Utils.drawRandomListElement(candidateAmounts, entry.getProbabilities());
                }

                // Double rewards in multiply mode, if specified.
                if (entry.isMpDouble() && scene.getPlayerCount() > 1) {
                    amount *= 2;
                }
                if (amount < 0) {
                    throw new IllegalArgumentException("Negative dungeon reward amount");
                }
                if (amount == 0) continue;

                // Roll items for this group.
                // Here, we have to handle stacking, or the client will not display results correctly.
                // For now, we use the following logic: If the possible drop item are a list of multiple
                // items,
                // we roll them separately. If not, we stack them. This should work out in practice, at
                // least
                // for the currently existing set of dungeons.
                if (entry.getItems().size() == 1) {
                    var item = new GameItem(entry.getItems().get(0), amount);
                    if (item.getItemData().isEquip()) {
                        for (int i = 0; i < amount; i++) {
                            rewards.add(i == 0 ? item : new GameItem(item.getItemData(), 1));
                        }
                    } else {
                        // GameItem's bag constructor caps materials; admission needs the full roll.
                        item.setCount(amount);
                        rewards.add(item);
                    }
                } else {
                    for (int i = 0; i < amount; i++) {
                        int itemId =
                                Utils.drawRandomListElement(entry.getItems(), entry.getItemProbabilities());
                        rewards.add(new GameItem(itemId, 1));
                    }
                }
            }
        } else {
            Grasscutter.getLogger()
                    .info("No drop data found for dungeon {}, falling back to preview data ...", dungeonData.getId());
            for (ItemParamData param : dungeonData.getRewardPreviewData().getPreviewItems()) {
                rewards.add(new GameItem(param.getId(), Math.max(param.getCount(), 1)));
            }
        }

        return rewards;
    }
}
