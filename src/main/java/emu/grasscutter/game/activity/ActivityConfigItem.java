package emu.grasscutter.game.activity;

import java.util.*;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@FieldDefaults(level = AccessLevel.PRIVATE)
public class ActivityConfigItem {
    int activityId;
    int activityType;
    int scheduleId;
    List<Integer> meetCondList;
    Date beginTime;
    Date openTime;
    Date closeTime;
    Date endTime;
    boolean disabled;
    String historyKey;

    transient ActivityHandler activityHandler;

    public void onLoad() {
        if (openTime == null) {
            this.openTime = beginTime;
        }

        if (closeTime == null) {
            this.closeTime = endTime;
        }
    }

    public void validateTimes() {
        if (beginTime == null || openTime == null || closeTime == null || endTime == null
                || beginTime.getTime() < 0
                || openTime.before(beginTime) || !closeTime.after(openTime) || endTime.before(closeTime))
            throw new IllegalArgumentException("活动须先开放再关闭，玩法期须位于排期内");
    }

    // Bundled schedules can use year 2999 to mean permanent. Keep their actual dates
    // for server decisions and apply ActivityScheduleStore's limit only on the wire.
    private static int clientSeconds(Date time) {
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, time.getTime() / 1000L));
    }

    public int clientBeginTime() {
        return clientSeconds(beginTime);
    }

    public int clientEndTime() {
        return clientSeconds(endTime);
    }

    public boolean isActiveAt(long time) {
        return !disabled && beginTime != null && endTime != null
                && time >= beginTime.getTime() && time < endTime.getTime();
    }

    public boolean isOpenAt(long time) {
        return isActiveAt(time) && openTime != null && closeTime != null
                && time >= openTime.getTime() && time < closeTime.getTime();
    }
}
