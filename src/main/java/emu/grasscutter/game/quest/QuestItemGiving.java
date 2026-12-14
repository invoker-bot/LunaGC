package emu.grasscutter.game.quest;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.giving.GivingData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.proto.ItemGivingReqOuterClass.ItemGivingReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.*;
import java.util.function.Consumer;

/** Validates an active quest delivery against the resource and the current owned stacks. */
public final class QuestItemGiving {
    public record Result(Retcode code, int groupId) {
        private Result(Retcode code) { this(code, 0); }
    }

    private final Player player;
    private final Inventory inventory;
    private final Consumer<Object> save;

    public QuestItemGiving(Player player) {
        this(player, DatabaseHelper::saveGameSync);
    }

    public QuestItemGiving(Player player, Consumer<Object> save) {
        this.player = player;
        this.inventory = player.getInventory();
        this.save = save;
    }

    private static boolean add(Map<Integer, Integer> totals, int id, int count) {
        if (id <= 0 || count <= 0) return false;
        long total = (long) totals.getOrDefault(id, 0) + count;
        if (total > Integer.MAX_VALUE) return false;
        totals.put(id, (int) total);
        return true;
    }

    private Map<Integer, Integer> offered(ItemGivingReq req) {
        var ids = new TreeMap<Integer, Integer>();
        for (var item : req.getItemParamListList())
            if (!add(ids, item.getItemId(), item.getCount())) return Map.of();

        var guids = new TreeMap<Integer, Integer>();
        for (var entry : req.getItemGuidCountMapMap().entrySet()) {
            var stack = inventory.getItemByGuid(entry.getKey());
            if (stack == null || stack.getGuid() != entry.getKey()
                    || inventory.getItemById(stack.getItemId()) != stack
                    || !add(guids, stack.getItemId(), entry.getValue())) return Map.of();
        }
        // Two descriptions of one payment must agree. Never add them together.
        if (ids.isEmpty()) return guids;
        return guids.isEmpty() || ids.equals(guids) ? ids : Map.of();
    }

    /** Zero denotes exact delivery, positive values identify an allowed group, -1 rejects it. */
    private static int match(GivingData data, Map<Integer, Integer> items) {
        if (items.isEmpty() || data.getGivingMethod() == null) return -1;
        switch (data.getGivingMethod()) {
            case GIVING_METHOD_EXACT, GIVING_METHOD_FAST -> {
                if (data.getExactItems() == null) return -1;
                var needed = new TreeMap<Integer, Integer>();
                for (var row : data.getExactItems()) {
                    if (row == null || row.getId() == 0 && row.getCount() == 0) continue;
                    if (!add(needed, row.getId(), row.getCount())) return -1;
                }
                return needed.equals(items) ? 0 : -1;
            }
            case GIVING_METHOD_GROUP, GIVING_METHOD_VAGUE_GROUP -> {
                if (data.getGivingGroupIds() == null || data.getGivingGroupCount() <= 0
                        || items.values().stream().mapToLong(Integer::longValue).sum()
                                != data.getGivingGroupCount()) return -1;
                for (var groupId : data.getGivingGroupIds()) {
                    if (groupId == null || groupId <= 0) continue;
                    var group = GameData.getGivingGroupDataMap().get(groupId.intValue());
                    if (group != null && group.getItemIds() != null
                            && group.getItemIds().containsAll(items.keySet())) return groupId;
                }
            }
            default -> { }
        }
        return -1;
    }

    public Result submit(ItemGivingReq req) {
        synchronized (inventory) {
            var records = player.getPlayerProgress().getItemGivings();
            int id = req.getGivingId();
            var record = records.get(id);
            if (id <= 0 || record == null || record.getGivingId() != id)
                return new Result(Retcode.RET_GIVING_NOT_ACTIVED);
            if (record.isFinished()) return new Result(Retcode.RET_GIVING_IS_FINISHED);
            if (player.getWorld() == null || player.getWorld().getHost() != player)
                return new Result(Retcode.RET_GIVING_NOT_IN_MY_WORLD);
            var data = GameData.getGivingDataMap().get(id);
            if (data == null || data.getGiveType() != GivingData.GiveType.QUEST)
                return new Result(Retcode.RET_GIVING_NOT_ACTIVED);

            try {
                if (record.getPayment() != null) return resume(record);
                if (records.values().stream().anyMatch(r -> r.getPayment() != null))
                    return new Result(Retcode.RET_GIVING_IS_FROZEN);
                var items = offered(req);
                int group = match(data, items);
                if (group < 0) return new Result(Retcode.RET_GIVING_ITEM_WRONG);

                var costs = new ArrayList<QuestMaterialPayment.Cost>();
                for (var entry : items.entrySet()) {
                    var item = inventory.getItemById(entry.getKey());
                    if (item == null || item.getItemData() == null
                            || item.getItemId() != entry.getKey() || item.getOwnerId() != player.getUid()
                            || item.getItemType() != ItemType.ITEM_MATERIAL || item.isDeleted()
                            || item.isLocked() || item.getCount() < entry.getValue()
                            || inventory.getItemByGuid(item.getGuid()) != item)
                        return new Result(Retcode.RET_GIVING_ITEM_WRONG);
                    if (data.isRemoveItem()) {
                        if (item.getSaveStamp() == null) save.accept(item);
                        costs.add(new QuestMaterialPayment.Cost(item, entry.getValue()));
                    }
                }
                if (!data.isRemoveItem()) return finish(record, group, items);
                record.setPayment(new QuestMaterialPayment(id, group, costs));
                try {
                    save.accept(player);
                } catch (RuntimeException error) {
                    record.setPayment(null);
                    throw error;
                }
                return resume(record);
            } catch (RuntimeException error) {
                Grasscutter.getLogger().error("Quest delivery {} interrupted for UID {}", id, player.getUid(), error);
                return new Result(Retcode.RET_SVR_ERROR);
            }
        }
    }

    private Result resume(ItemGiveRecord record) {
        var payment = record.getPayment();
        int id = record.getGivingId();
        var data = GameData.getGivingDataMap().get(id);
        var items = payment.totals();
        if (data == null || !data.isRemoveItem() || data.getGiveType() != GivingData.GiveType.QUEST
                || id != payment.getActionId() || payment.getOperationId() == null
                || match(data, items) != payment.getGroupId())
            return new Result(Retcode.RET_GIVING_IS_FROZEN);

        // This intent was saved at submission, or loaded from an earlier interrupted attempt.
        for (var cost : payment.getCosts())
            inventory.debitQuestCost(cost, payment.getOperationId(), save);
        return finish(record, payment.getGroupId(), items);
    }

    private Result finish(ItemGiveRecord record, int group, Map<Integer, Integer> items) {
        var records = player.getPlayerProgress().getItemGivings();
        int id = record.getGivingId();
        var done = ItemGiveRecord.builder().givingId(id).configId(record.getConfigId())
                .groupId(group).lastGroupId(record.getLastGroupId()).givenItems(new HashMap<>(items))
                .finished(true).build();
        records.put(id, done);
        try {
            save.accept(player);
        } catch (RuntimeException error) {
            records.put(id, record);
            throw error;
        }
        var quests = player.getQuestManager();
        quests.sendGivingRecords();
        quests.queueEvent(QuestContent.QUEST_CONTENT_FINISH_ITEM_GIVING, id, group);
        quests.queueEvent(QuestCond.QUEST_COND_ITEM_GIVING_FINISHED, id, group);
        return new Result(Retcode.RET_SUCC, group);
    }

    public void recover() {
        synchronized (inventory) {
            for (var record : new ArrayList<>(player.getPlayerProgress().getItemGivings().values())) {
                if (record.isFinished() || record.getPayment() == null) continue;
                try {
                    resume(record);
                } catch (RuntimeException error) {
                    Grasscutter.getLogger().warn("Quest delivery {} still pending for UID {}",
                            record.getGivingId(), player.getUid(), error);
                }
            }
        }
    }
}
