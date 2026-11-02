package emu.grasscutter.game.activity;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.game.activity.salesman.SalesmanSchedule;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;

public final class HistoricalActivityService {
    private HistoricalActivityService() {}

    public static List<HistoricalActivity> catalogue() throws IOException {
        var bundled =
                Arrays.asList(
                        JsonUtils.decode(
                                new String(
                                        FileUtils.readResource("/defaults/data/ActivityHistory.json"),
                                        StandardCharsets.UTF_8),
                                HistoricalActivity[].class));
        var local = FileUtils.getDataUserPath("ActivityHistory.json");
        var entries =
                mergeCatalogue(
                        bundled,
                        Files.isRegularFile(local)
                                ? JsonUtils.loadToList(local, HistoricalActivity.class)
                                : List.of(),
                        ActivityManager.getScheduleActivityConfigMap().values());
        entries.sort(
                Comparator.comparingLong(
                                (HistoricalActivity item) -> {
                                    long time = HistoricalActivity.epoch(item.getOfficialBeginTime());
                                    return time == 0 ? Long.MAX_VALUE : time;
                                })
                        .thenComparingInt(HistoricalActivity::getActivityId));
        return entries;
    }

    /** Existing generated/user catalogues must not hide newly bundled historical sessions. */
    public static List<HistoricalActivity> mergeCatalogue(
            List<HistoricalActivity> bundled, List<HistoricalActivity> local) {
        return mergeCatalogue(bundled, local, List.of());
    }

    /** Existing generated/user catalogues must not hide newly bundled historical sessions. */
    public static List<HistoricalActivity> mergeCatalogue(
            List<HistoricalActivity> bundled,
            List<HistoricalActivity> local,
            Collection<ActivityConfigItem> configured) {
        var entries = new LinkedHashMap<String, HistoricalActivity>();
        bundled.forEach(row -> entries.put(row.getKey(), row));
        for (var row : local) {
            var copy = JsonUtils.decode(JsonUtils.encode(row), HistoricalActivity.class);
            var original = entries.get(row.getKey());
            if (original != null) copy.inheritSourceMetadata(original);
            entries.put(copy.getKey(), copy);
        }
        var configuredKeys = new HashSet<String>();
        for (var schedule : configured) {
            var key = schedule.getHistoryKey();
            if (key == null || key.isBlank()) continue;
            configuredKeys.add(key);
            if (entries.containsKey(key)) continue;
            var template =
                    entries.values().stream()
                            .filter(row -> row.getActivityId() == schedule.getActivityId())
                            .findFirst()
                            .orElse(null);
            if (template == null) continue;
            // An older bundled resource key can remain in ActivityConfig without a local catalogue.
            var compatibility = new HistoricalActivity();
            compatibility.setKey(key);
            compatibility.setActivityId(template.getActivityId());
            compatibility.setActivityType(template.getActivityType());
            compatibility.setTypeName(template.getTypeName());
            compatibility.setScheduleId(template.getScheduleId());
            compatibility.setName("旧排期 · " + template.getName());
            compatibility.setResourceMatch("configured-resource");
            entries.put(key, compatibility);
        }
        var historicalIds = new HashSet<Integer>();
        entries.values().stream()
                .filter(HistoricalActivity::isHistorical)
                .filter(row -> row.getActivityId() > 0)
                .forEach(row -> historicalIds.add(row.getActivityId()));
        return new ArrayList<>(
                entries.values().stream()
                        .filter(
                                row ->
                                        !row.getKey().startsWith("resource-")
                                                || !historicalIds.contains(row.getActivityId())
                                                || configuredKeys.contains(row.getKey()))
                        .toList());
    }

    public static Map<String, Object> list() throws IOException {
        var configs = ActivityManager.getScheduleActivityConfigMap().values();
        var rows = new ArrayList<Map<String, Object>>();
        long now = System.currentTimeMillis();
        for (var event : catalogue()) {
            var config =
                    configs.stream()
                            .filter(
                                    item ->
                                            item.getActivityId() == event.getActivityId()
                                                    && Objects.equals(item.getHistoryKey(), event.getKey()))
                            .findFirst()
                            .orElse(null);
            var row = new LinkedHashMap<String, Object>();
            row.put("key", event.getKey());
            row.put("activityId", event.getActivityId());
            row.put("name", event.getName());
            row.put("version", event.getVersion());
            row.put("typeName", event.getTypeName());
            row.put("durationSeconds", event.durationMillis() / 1000);
            row.put("sourceUrl", event.getSourceUrl());
            row.put("historical", event.isHistorical());
            row.put("sourcePage", event.getSourcePage());
            row.put("categories", event.getCategories());
            row.put("resourceMatch", event.getResourceMatch());
            row.put("candidateActivityIds", event.getCandidateActivityIds());
            row.put("officialBeginTime", event.getOfficialBeginTime());
            row.put("officialEndTime", event.getOfficialEndTime());
            row.put("officialBeginDescription", event.getOfficialBeginDescription());
            row.put("officialEndDescription", event.getOfficialEndDescription());
            boolean resource = GameData.getActivityDataMap().containsKey(event.getActivityId());
            row.put("resourceAvailable", resource);
            row.put("canEnable", event.getActivityId() > 0 && resource && event.hasKnownType());
            row.put("active", config != null && config.isActiveAt(now));
            row.put("disabled", config != null && config.isDisabled());
            row.put("status", ActivityScheduleStore.status(config, now));
            row.put("scheduleId", config == null ? 0 : config.getScheduleId());
            row.put("beginTime", config == null ? 0 : config.getBeginTime().getTime() / 1000);
            row.put("endTime", config == null ? 0 : config.getEndTime().getTime() / 1000);
            row.put("openTime", config == null ? 0 : config.getOpenTime().getTime() / 1000);
            row.put("closeTime", config == null ? 0 : config.getCloseTime().getTime() / 1000);
            row.put(
                    "restoration",
                    event.getActivityId() == 5001
                                    || event.getActivityId() == 5003
                                    || event.getActivityId() == 2001
                            ? "还原中"
                            : event.getActivityId() <= 0 ? "待匹配资源" : "待还原");
            long titleCount =
                    event.getActivityId() == 5001
                            ? GameData.getMpPlayWatcherDataMap().values().stream()
                                    .filter(watcher -> watcher.getMpPlayId() == 1 && !watcher.isDisuse())
                                    .count()
                            : 0;
            row.put("settlementTitleCount", titleCount);
            var salesman = event.getActivityId() == 5003 ? SalesmanSchedule.source() : null;
            long salesmanDays =
                    salesman == null
                            ? 0
                            : salesman.getDailyConfigIdList().stream()
                                    .filter(id -> GameData.getSalesmanDailyDataMap().containsKey(id.intValue()))
                                    .count();
            var salesmanRewards = new HashSet<Integer>();
            if (salesman != null) {
                salesmanRewards.addAll(salesman.getNormalRewardIdList());
                salesmanRewards.addAll(salesman.getSpecialRewardIdList());
            }
            long salesmanRewardCount =
                    salesmanRewards.stream()
                            .filter(id -> GameData.getRewardDataMap().containsKey(id.intValue()))
                            .count();
            row.put("salesmanDayCount", salesmanDays);
            row.put("salesmanRewardCount", salesmanRewardCount);
            row.put(
                    "salesmanResourcesReady",
                    salesman != null
                            && SalesmanSchedule.resourcesAvailable()
                            && emu.grasscutter.game.activity.salesman.SalesmanNpcScene.resourcesAvailable());
            row.put(
                    "restorationNote",
                    event.getActivityId() == 5001
                            ? "活动入口要求冒险等阶达到 16 级，玩法解锁还需完成引导任务。已接入场景、13 项任务、7.1 通知、整队匹配、个人树脂领奖及 "
                                    + titleCount
                                    + " 项结算称号；完整多人挑战与称号显示待实机验证"
                            : event.getActivityId() == 5003
                                    ? "已加载 "
                                            + salesmanDays
                                            + " 天材料、"
                                            + salesmanRewardCount
                                            + " 组首期奖励，已接入七处立本、每日对话、凌晨 4"
                                            + " 点换日、材料提交、累计开匣机会、七匣不重复抽取与实际发奖；客户端完整流程待验证"
                                    : event.getActivityId() == 2001
                                            ? "已恢复六处探索区域、118 个碎屑点、两轮区域任务，以及陨星回收的 60"
                                                    + " 处营地、难度选择、封印战斗、各玩家独立 20 树脂领奖和六项累计任务；进度与货币 109"
                                                    + " 保存到各人排期，已接入活动商店信用兑换、真实发货与独立限购。大型陨星已接入原始四组入口、全队同意后直接挑战或跨世界"
                                                    + " 2–4 人匹配、全员加载后准备、原始难度与战斗脚本，以及各玩家独立 40"
                                                    + " 树脂领奖；未领机关可从原排期记录恢复，保留参加者资格、个人奖励与防重复凭证。精粹可兑换第二页全部"
                                                    + " 15 项原始商品，两种代币独立扣费与限购。已接入中型 14 次、大型 7"
                                                    + " 次的个人领奖条件、原生进度通知与重载恢复；GM 可按完整条件领取菲谢尔，角色转化和防重保存已接入。三章任务接取与第三章支线即时解锁已接入。货币显示、完整结算称号、剧情演出与地图交互、菲谢尔原生领取按钮仍待补齐，客户端完整流程待实机验证"
                                            : !resource
                                                    ? event.getCategories().contains("网页活动")
                                                            ? "网页活动历史资料；网页玩法不随客户端资源提供，暂不能在游戏中复刻"
                                                            : event.isHistorical()
                                                                    ? "历史期次已收录；当前客户端资源尚未匹配，暂不能复刻此期玩法"
                                                                    : "本资源版本缺少活动记录，暂不能开启"
                                                    : !event.hasKnownType() ? "活动类型编号尚未核实，暂不能开启" : "可管理活动排期；专属玩法尚未完成客户端验证");
            rows.add(row);
        }
        return Map.of(
                "retcode",
                0,
                "activities",
                rows,
                "order",
                "release-ascending",
                "coverage",
                Map.of(
                        "historicalSessions",
                                rows.stream().filter(row -> Boolean.TRUE.equals(row.get("historical"))).count(),
                        "boundSessions",
                                rows.stream()
                                        .filter(
                                                row ->
                                                        Boolean.TRUE.equals(row.get("historical"))
                                                                && (int) row.get("activityId") > 0)
                                        .count(),
                        "unboundSessions",
                                rows.stream()
                                        .filter(
                                                row ->
                                                        Boolean.TRUE.equals(row.get("historical"))
                                                                && (int) row.get("activityId") == 0)
                                        .count(),
                        "resourceOnlyEntries",
                                rows.stream().filter(row -> !Boolean.TRUE.equals(row.get("historical"))).count()));
    }

    public static synchronized Map<String, Object> update(
            String key, String action, int days, Long endTime) throws IOException {
        return update(key, action, days, null, endTime);
    }

    public static synchronized Map<String, Object> update(
            String key, String action, int days, Long beginTime, Long endTime) throws IOException {
        var event =
                catalogue().stream()
                        .filter(item -> Objects.equals(item.getKey(), key))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("活动记录不存在"));
        if (event.getActivityId() <= 0) throw new IllegalArgumentException("该历史期次尚未匹配客户端活动资源，暂不能复刻");
        var current = DataLoader.loadList("ActivityConfig.json", ActivityConfigItem.class);
        long now = System.currentTimeMillis();
        boolean dates = "schedule".equals(action) || "reschedule".equals(action);
        if (dates && endTime == null) throw new IllegalArgumentException("请填写有效的关闭时间");
        if ("schedule".equals(action) && beginTime == null)
            throw new IllegalArgumentException("请填写有效的开放时间");
        var next =
                dates && beginTime != null
                        ? ActivityScheduleStore.schedule(current, event, beginTime, endTime, now)
                        : "reschedule".equals(action)
                                ? ActivityScheduleStore.reschedule(current, event, endTime, now)
                                : ActivityScheduleStore.plan(current, event, action, days, now);
        var prepared = ActivityManager.prepareConfiguration(next);
        ActivityScheduleStore.write(FileUtils.getDataUserPath("ActivityConfig.json"), next);
        ActivityManager.installConfiguration(prepared);
        int synced = 0;
        int failed = 0;
        for (var player : Grasscutter.getGameServer().getPlayers().values()) {
            if (player.getActivityManager() == null) continue;
            try {
                player.getActivityManager().refreshActivities();
                synced++;
            } catch (Exception e) {
                failed++;
                Grasscutter.getLogger().warn("Activity sync failed for UID {}", player.getUid(), e);
            }
        }
        var selected =
                next.stream().filter(item -> item.getActivityId() == event.getActivityId()).findFirst();
        return Map.ofEntries(
                Map.entry("retcode", 0),
                Map.entry("activityId", event.getActivityId()),
                Map.entry("action", action),
                Map.entry("syncedPlayers", synced),
                Map.entry("syncFailures", failed),
                Map.entry("scheduleId", selected.map(ActivityConfigItem::getScheduleId).orElse(0)),
                Map.entry(
                        "beginTime", selected.map(item -> item.getBeginTime().getTime() / 1000).orElse(0L)),
                Map.entry("openTime", selected.map(item -> item.getOpenTime().getTime() / 1000).orElse(0L)),
                Map.entry(
                        "closeTime", selected.map(item -> item.getCloseTime().getTime() / 1000).orElse(0L)),
                Map.entry("status", ActivityScheduleStore.status(selected.orElse(null), now)),
                Map.entry("endTime", selected.map(item -> item.getEndTime().getTime() / 1000).orElse(0L)));
    }
}
