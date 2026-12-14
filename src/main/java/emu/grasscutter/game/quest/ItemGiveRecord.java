package emu.grasscutter.game.quest;

import dev.morphia.annotations.Entity;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.giving.GivingData.GiveMethod;
import emu.grasscutter.net.proto.GivingRecordOuterClass.GivingRecord;
import java.util.*;
import lombok.*;

@Data
@Entity
@Builder
@NoArgsConstructor
@AllArgsConstructor
public final class ItemGiveRecord {
    /**
     * Provides a builder for an item give record. Uses information from game resources.
     *
     * @param givingId The ID of the giving action.
     * @return A builder for an item give record.
     */
    public static ItemGiveRecord resolve(int givingId) {
        var givingData = GameData.getGivingDataMap().get(givingId);
        if (givingData == null)
            throw new RuntimeException("No giving data found for " + givingId + ".");

        var builder = ItemGiveRecord.builder().givingId(givingId).finished(false);

        // Create a map.
        var givenItems = new HashMap<Integer, Integer>();
        if (givingData.getGivingMethod() == GiveMethod.GIVING_METHOD_EXACT
                || givingData.getGivingMethod() == GiveMethod.GIVING_METHOD_FAST) {
            if (givingData.getExactItems() != null) {
                for (var item : givingData.getExactItems()) {
                    if (item != null && item.getItemId() > 0 && item.getCount() > 0)
                        givenItems.put(item.getItemId(), 0);
                }
            }
        } else if (givingData.getGivingGroupIds() != null) {
            givingData
                    .getGivingGroupIds()
                    .forEach(
                            groupId -> {
                                var groupData = GameData.getGivingGroupDataMap().get((int) groupId);
                                if (groupData == null || groupData.getItemIds() == null) return;

                                // Add all items in the group.
                                for (var itemId : groupData.getItemIds())
                                    if (itemId != null && itemId > 0) givenItems.put(itemId, 0);
                            });
        }

        return builder.givenItems(givenItems).build();
    }

    private int givingId;
    private int configId;

    private int groupId;
    private int lastGroupId;

    private boolean finished;
    private Map<Integer, Integer> givenItems;
    private QuestMaterialPayment payment;

    /**
     * @return A serialized protobuf object.
     */
    public GivingRecord toProto() {
        return GivingRecord.newBuilder()
                .setGivingId(this.getGivingId())
                .setConfigId(this.getConfigId())
                .setGroupId(this.getGroupId())
                .setLastGroupId(this.getLastGroupId())
                .setIsFinished(this.isFinished())
                .setIsGadgetGiving(false)
                .putAllMaterialCntMap(this.givenItems == null ? Map.of() : this.givenItems)
                .build();
    }
}
