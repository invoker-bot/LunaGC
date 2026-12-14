package emu.grasscutter.game.quest;

import dev.morphia.annotations.Entity;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.BargainData;
import emu.grasscutter.net.proto.BargainResultTypeOuterClass.BargainResultType;
import emu.grasscutter.net.proto.BargainSnapshotOuterClass.BargainSnapshot;
import emu.grasscutter.utils.Utils;
import lombok.*;

@Data
@Entity
@Builder(toBuilder = true)
@NoArgsConstructor
@AllArgsConstructor
public final class BargainRecord {
    /**
     * Provides an instance of a bargain record. Uses information from game resources.
     *
     * @param bargainId The ID of the bargain.
     * @return An instance of a bargain record.
     */
    public static BargainRecord resolve(int bargainId) {
        var bargainData = GameData.getBargainDataMap().get(bargainId);
        if (bargainData == null)
            throw new RuntimeException("No bargain data found for " + bargainId + ".");

        return BargainRecord.builder().bargainId(bargainId).build().determineBase(bargainData);
    }

    private int bargainId;
    private int lowestPrice;
    private int expectedPrice;

    private int currentMood;

    private boolean finished;
    private BargainResultType result;
    private QuestMaterialPayment payment;

    /** Determines the price of the bargain. */
    public BargainRecord determineBase(BargainData data) {
        // Set the expected price.
        var price = data.getExpectedValue();
        this.setExpectedPrice(Utils.randomRange(price.get(0), price.get(1)));
        // Set the lowest price.
        this.setLowestPrice(price.get(0));

        // Set the base mood.
        var mood = data.getRandomMood();
        this.setCurrentMood(Utils.randomRange(mood.get(0), mood.get(1)));

        return this;
    }

    /** Evaluate on a copy so failed writes cannot silently alter the next offer. */
    public BargainRecord evaluate(int offer, BargainData data) {
        if (finished || payment != null || offer <= 0 || lowestPrice < 1 || expectedPrice < lowestPrice)
            throw new IllegalStateException("Invalid or finished bargain");
        var next = toBuilder();
        int threshold = Math.max(lowestPrice, expectedPrice - Math.max(0, currentMood) / 100);
        if (offer >= threshold) {
            return next.finished(true).result(BargainResultType.BARGAIN_COMPLETE_SUCC).build();
        }
        if (data.getSingleFailMoodDeduction() <= 0)
            throw new IllegalStateException("Missing mood penalty for bargain " + bargainId);
        int limit = Math.max(0, data.getMoodLowLimit());
        int mood = (int) Math.max(limit, (long) currentMood - data.getSingleFailMoodDeduction());
        boolean exhausted = mood == limit;
        return next.currentMood(mood).finished(exhausted).result(exhausted
                ? BargainResultType.BARGAIN_COMPLETE_FAIL : BargainResultType.BARGAIN_SINGLE_FAIL).build();
    }

    public BargainSnapshot toSnapshot() {
        // Only the ID and mood are confirmed. The price bounds belong to the server.
        return BargainSnapshot.newBuilder().setBargainId(bargainId).setCurMood(currentMood).build();
    }
}
