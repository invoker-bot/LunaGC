package emu.grasscutter.game.activity;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;

public final class ActivityScheduleStore {
    private static final Gson SCHEDULE_JSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .setDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX")
                    .disableHtmlEscaping()
                    .create();

    private ActivityScheduleStore() {}

    /** Pure planning: no live config is mutated before validation and a successful disk write. */
    public static List<ActivityConfigItem> plan(
            List<ActivityConfigItem> current,
            HistoricalActivity event,
            String action,
            int durationDays,
            long now) {
        if (!Set.of("enable", "disable", "rerun").contains(action))
            throw new IllegalArgumentException("action 必须为 enable、disable 或 rerun");
        if (durationDays < 0 || durationDays > 365)
            throw new IllegalArgumentException("开启天数必须在 1 到 365 之间，0 表示历史时长");
        var result = new ArrayList<ActivityConfigItem>();
        ActivityConfigItem selected = null;
        for (var item : current) {
            var copy = SCHEDULE_JSON.fromJson(SCHEDULE_JSON.toJson(item), ActivityConfigItem.class);
            copy.onLoad();
            if (copy.getActivityId() == event.getActivityId()) selected = copy;
            else result.add(copy);
        }
        if ("disable".equals(action)) {
            if (selected != null) {
                selected.setDisabled(true);
                result.add(selected);
            }
            return result;
        }
        if (!event.hasKnownType()) throw new IllegalArgumentException("活动类型尚未核实，暂不能开启");
        boolean resume =
                "enable".equals(action)
                        && selected != null
                        && Objects.equals(selected.getHistoryKey(), event.getKey())
                        && selected.getEndTime().getTime() > now;
        if (!resume) {
            int nextSchedule =
                    selected == null
                            ? event.getScheduleId()
                            : Math.addExact(Math.max(event.getScheduleId(), selected.getScheduleId()), 1);
            var occupied = new HashSet<Integer>();
            current.forEach(item -> occupied.add(item.getScheduleId()));
            while (occupied.contains(nextSchedule)) nextSchedule = Math.addExact(nextSchedule, 1);
            selected = new ActivityConfigItem();
            selected.setActivityId(event.getActivityId());
            selected.setActivityType(event.getActivityType());
            selected.setScheduleId(nextSchedule);
            selected.setHistoryKey(event.getKey());
            selected.setMeetCondList(List.of());
            selected.setBeginTime(new Date(now));
            long duration =
                    durationDays == 0 ? event.durationMillis() : Duration.ofDays(durationDays).toMillis();
            selected.setEndTime(new Date(Math.addExact(now, duration)));
            selected.onLoad();
        }
        selected.setDisabled(false);
        result.add(selected);
        result.sort(Comparator.comparingInt(ActivityConfigItem::getActivityId));
        return result;
    }

    public static List<ActivityConfigItem> reschedule(
            List<ActivityConfigItem> current, HistoricalActivity event, long endTime, long now) {
        var selected =
                current.stream()
                        .filter(
                                item ->
                                        item.getActivityId() == event.getActivityId()
                                                && Objects.equals(item.getHistoryKey(), event.getKey()))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("该活动尚无对应排期，请先开启或复刻"));
        return schedule(current, event, selected.getBeginTime().getTime(), endTime, now);
    }

    /** Edit an existing history's window without resetting progress; a new history gets a new ID. */
    public static List<ActivityConfigItem> schedule(
            List<ActivityConfigItem> current, HistoricalActivity event, long beginTime, long endTime, long now) {
        if (beginTime < 0 || endTime <= now || endTime <= beginTime
                || endTime > Integer.MAX_VALUE * 1000L)
            throw new IllegalArgumentException("关闭时间须晚于开放时间和当前时间，且不超过 2038 年协议上限");
        var selected = current.stream()
                .filter(item -> item.getActivityId() == event.getActivityId()
                        && Objects.equals(item.getHistoryKey(), event.getKey()))
                .findFirst().orElse(null);
        if (selected == null) {
            // Validate type and allocate a collision-free identity using the existing rerun path.
            var result = plan(current, event, "rerun", 0, beginTime);
            var added = result.stream().filter(item -> item.getActivityId() == event.getActivityId())
                    .findFirst().orElseThrow();
            added.setEndTime(new Date(endTime));
            added.setCloseTime(new Date(endTime));
            added.validateTimes();
            return result;
        }
        if (selected.getBeginTime() == null || selected.getEndTime() == null)
            throw new IllegalArgumentException("原活动时间无效，请重新复刻");
        long preparation = selected.getOpenTime() == null ? 0
                : Math.max(0, selected.getOpenTime().getTime() - selected.getBeginTime().getTime());
        long claimPeriod = selected.getCloseTime() == null ? 0
                : Math.max(0, selected.getEndTime().getTime() - selected.getCloseTime().getTime());
        var result = new ArrayList<ActivityConfigItem>();
        for (var item : current) {
            var copy = SCHEDULE_JSON.fromJson(SCHEDULE_JSON.toJson(item), ActivityConfigItem.class);
            if (item == selected) {
                copy.setBeginTime(new Date(beginTime));
                copy.setOpenTime(new Date(Math.addExact(beginTime, preparation)));
                copy.setEndTime(new Date(endTime));
                copy.setCloseTime(new Date(Math.subtractExact(endTime, claimPeriod)));
            }
            copy.onLoad();
            if (item == selected) copy.validateTimes();
            result.add(copy);
        }
        return result;
    }

    public static String status(ActivityConfigItem item, long now) {
        if (item == null) return "unscheduled";
        if (item.isDisabled()) return "disabled";
        if (now < item.getBeginTime().getTime()) return "upcoming";
        if (now >= item.getEndTime().getTime()) return "ended";
        if (item.getOpenTime() != null && now < item.getOpenTime().getTime()) return "preparing";
        if (item.getCloseTime() != null && now >= item.getCloseTime().getTime()) return "claim";
        return "active";
    }

    public static int requestedDays(JsonObject request) {
        try {
            int days =
                    request.has("durationDays")
                            ? request.get("durationDays").getAsBigDecimal().intValueExact()
                            : 0;
            if (days >= 0 && days <= 365) return days;
        } catch (RuntimeException ignored) {
        }
        throw new IllegalArgumentException("复刻时长须为 1–365 的整数天数，0 表示原活动时长");
    }

    public static long requestedEnd(JsonObject request) {
        return requestedTime(request, "endTime", "关闭");
    }

    public static long requestedBegin(JsonObject request) {
        return requestedTime(request, "beginTime", "开放");
    }

    private static long requestedTime(JsonObject request, String field, String label) {
        try {
            var value = request.getAsJsonPrimitive(field);
            if (!value.isNumber()) throw new IllegalArgumentException();
            return Math.multiplyExact(value.getAsBigDecimal().longValueExact(), 1000);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("请填写有效的" + label + "时间（整数秒）");
        }
    }

    public static void write(Path path, List<ActivityConfigItem> items) throws IOException {
        var target = path.toAbsolutePath();
        Files.createDirectories(target.getParent());
        var temp = Files.createTempFile(target.getParent(), "activities-", ".json.tmp");
        try {
            Files.writeString(temp, SCHEDULE_JSON.toJson(items) + "\n", StandardCharsets.UTF_8);
            try {
                Files.move(
                        temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
