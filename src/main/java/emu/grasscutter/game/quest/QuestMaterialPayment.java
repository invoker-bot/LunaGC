package emu.grasscutter.game.quest;

import dev.morphia.annotations.Entity;
import emu.grasscutter.game.inventory.GameItem;
import java.util.*;
import lombok.*;

/** Records the exact owned stacks to charge for an accepted quest action. */
@Getter
@Entity
@NoArgsConstructor
public final class QuestMaterialPayment {
    private String operationId;
    private int actionId;
    private int groupId;
    private List<Cost> costs;

    @Getter
    @Entity
    @NoArgsConstructor
    public static final class Cost {
        private int itemId;
        private int count;
        private int before;
        private String objectId;

        Cost(GameItem item, int count) {
            this.itemId = item.getItemId();
            this.count = count;
            this.before = item.getCount();
            this.objectId = item.getObjectId().toHexString();
        }
    }

    QuestMaterialPayment(int actionId, int groupId, List<Cost> costs) {
        operationId = UUID.randomUUID().toString();
        this.actionId = actionId;
        this.groupId = groupId;
        this.costs = new ArrayList<>(costs);
    }

    Map<Integer, Integer> totals() {
        var result = new LinkedHashMap<Integer, Integer>();
        for (Cost cost : costs) {
            if (cost.itemId <= 0 || cost.count <= 0 || cost.before < cost.count
                    || !org.bson.types.ObjectId.isValid(cost.objectId)
                    || result.put(cost.itemId, cost.count) != null) {
                throw new IllegalStateException("Invalid quest material receipt");
            }
        }
        if (result.isEmpty()) throw new IllegalStateException("Empty quest material receipt");
        return result;
    }
}
