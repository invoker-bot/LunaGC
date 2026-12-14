package emu.grasscutter.game.quest;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BargainData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.proto.BargainResultTypeOuterClass.BargainResultType;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import java.util.*;
import java.util.function.Consumer;

public final class QuestBargain {
    public record Result(Retcode code, BargainRecord record) {}

    private final Player player;
    private final Inventory inventory;
    private final Consumer<Object> save;

    public QuestBargain(Player player) {
        this(player, DatabaseHelper::saveGameSync);
    }

    public QuestBargain(Player player, Consumer<Object> save) {
        this.player = player;
        this.inventory = player.getInventory();
        this.save = save;
    }

    public Result offer(int id, int price) {
        synchronized (inventory) {
            var progress = player.getPlayerProgress();
            var record = progress.getBargains().get(id);
            var data = GameData.getBargainDataMap().get(id);
            if (record == null || record.getBargainId() != id || data == null)
                return new Result(Retcode.RET_BARGAIN_NOT_ACTIVATED, null);
            if (record.isFinished()) return new Result(Retcode.RET_BARGAIN_FINISHED, record);
            if (price <= 0 || player.getWorld() == null || player.getWorld().getHost() != player)
                return new Result(Retcode.RET_FAIL, record);
            try {
                if (record.getPayment() != null) return resume(record, data);
                if (progress.hasPendingQuestPayment()) return new Result(Retcode.RET_SVR_ERROR, record);
                var item = inventory.getItemById(data.getItemId());
                int available = item == null ? 0 : item.getCount();
                if (item != null && (item.getOwnerId() != player.getUid()
                        || item.getItemId() != data.getItemId() || item.getItemData() == null
                        || item.getItemType() != ItemType.ITEM_MATERIAL
                        || inventory.getItemByGuid(item.getGuid()) != item || item.isDeleted() || item.isLocked()))
                    return new Result(Retcode.RET_ITEM_NOT_USABLE, record);
                if (available < record.getLowestPrice()) {
                    // A low offer alone is not proof of insufficient quest funds.
                    var failed = record.toBuilder().finished(true)
                            .result(BargainResultType.BARGAIN_COMPLETE_FAIL).build();
                    persist(record, failed, QuestContent.QUEST_CONTENT_ITEM_LESS_THAN_BARGAIN);
                    return new Result(Retcode.RET_ITEM_COUNT_NOT_ENOUGH, failed);
                }
                if (item == null || price > available)
                    return new Result(Retcode.RET_ITEM_COUNT_NOT_ENOUGH, record);
                var next = record.evaluate(price, data);
                if (next.getResult() != BargainResultType.BARGAIN_COMPLETE_SUCC) {
                    return persist(record, next, next.isFinished() ? QuestContent.QUEST_CONTENT_BARGAIN_FAIL : null);
                }
                if (!data.isDeleteItem()) return persist(record, next, QuestContent.QUEST_CONTENT_BARGAIN_SUCC);
                if (item.getSaveStamp() == null) save.accept(item);
                var payment = new QuestMaterialPayment(id, 0, List.of(new QuestMaterialPayment.Cost(item, price)));
                record.setPayment(payment);
                try {
                    save.accept(player);
                } catch (RuntimeException error) {
                    record.setPayment(null);
                    throw error;
                }
                return resume(record, data);
            } catch (RuntimeException error) {
                Grasscutter.getLogger().error("Bargain {} interrupted for UID {}", id, player.getUid(), error);
                return new Result(Retcode.RET_SVR_ERROR, record);
            }
        }
    }

    private Result resume(BargainRecord record, BargainData data) {
        var payment = record.getPayment();
        if (data == null || !data.isDeleteItem() || data.getId() != record.getBargainId()
                || payment.getActionId() != record.getBargainId() || payment.getOperationId() == null
                || payment.getCosts().size() != 1 || !payment.totals().containsKey(data.getItemId()))
            throw new IllegalStateException("Mismatched bargain payment");
        var cost = payment.getCosts().get(0);
        inventory.debitQuestCost(cost, payment.getOperationId(), save);
        var next = record.toBuilder().payment(null).finished(true)
                .result(BargainResultType.BARGAIN_COMPLETE_SUCC).build();
        return persist(record, next, QuestContent.QUEST_CONTENT_BARGAIN_SUCC);
    }

    private Result persist(BargainRecord previous, BargainRecord next, QuestContent event) {
        var bargains = player.getPlayerProgress().getBargains();
        int id = next.getBargainId();
        bargains.put(id, next);
        try {
            save.accept(player);
        } catch (RuntimeException error) {
            bargains.put(id, previous);
            throw error;
        }
        if (event != null) player.getQuestManager().queueEvent(event, id, 0);
        return new Result(Retcode.RET_SUCC, next);
    }

    public void recover() {
        synchronized (inventory) {
            for (var record : new ArrayList<>(player.getPlayerProgress().getBargains().values())) {
                if (record.isFinished() || record.getPayment() == null) continue;
                try {
                    resume(record, GameData.getBargainDataMap().get(record.getBargainId()));
                } catch (RuntimeException error) {
                    Grasscutter.getLogger().warn("Bargain {} still pending for UID {}",
                            record.getBargainId(), player.getUid(), error);
                }
            }
        }
    }
}
