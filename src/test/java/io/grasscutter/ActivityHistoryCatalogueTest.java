package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import emu.grasscutter.game.activity.ActivityConfigItem;
import emu.grasscutter.game.activity.HistoricalActivity;
import emu.grasscutter.game.activity.HistoricalActivityService;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class ActivityHistoryCatalogueTest {
    private ActivityConfigItem configuredResource() {
        var configured = new ActivityConfigItem();
        configured.setActivityId(5003);
        configured.setHistoryKey("resource-5003");
        return configured;
    }

    @Test
    void configuredResourceEntryStaysManageableAfterItsHistoryIsMatched() throws Exception {
        var legacy = new HistoricalActivity();
        legacy.setKey("resource-5003");
        legacy.setActivityId(5003);
        legacy.setName("本地旧资源标题");
        var merged =
                HistoricalActivityService.mergeCatalogue(
                        bundled(), List.of(legacy), List.of(configuredResource()));
        assertTrue(
                merged.stream()
                        .anyMatch(
                                row -> row.getKey().equals("resource-5003") && row.getName().equals("本地旧资源标题")),
                "Existing configured keys must retain their management entry");
    }

    @Test
    void configuredResourceKeySurvivesEvenWhenOnlyTheNewBundleIsAvailable() throws Exception {
        var merged =
                HistoricalActivityService.mergeCatalogue(
                        bundled(), List.of(), List.of(configuredResource()));
        var compatibility =
                merged.stream()
                        .filter(row -> row.getKey().equals("resource-5003"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(5003, compatibility.getActivityId());
        assertFalse(
                compatibility.isHistorical(),
                "A compatibility entry must not invent another source session");
        assertTrue(compatibility.hasKnownType());
    }

    private List<HistoricalActivity> bundled() throws Exception {
        return Arrays.asList(
                new Gson()
                        .fromJson(
                                new String(
                                        Objects.requireNonNull(
                                                        getClass().getResourceAsStream("/defaults/data/ActivityHistory.json"))
                                                .readAllBytes(),
                                        java.nio.charset.StandardCharsets.UTF_8),
                                HistoricalActivity[].class));
    }

    @Test
    void missingOpeningDateUsesFallbackDurationInsteadOfTimeSince1970() throws Exception {
        long fallback = java.time.Duration.ofDays(7).toMillis();
        var event = new HistoricalActivity();
        event.setOfficialEndTime("2024-11-19T14:59:00+08:00");
        assertEquals(fallback, event.durationMillis());
        event.setOfficialBeginTime("");
        assertEquals(fallback, event.durationMillis());
        event.setOfficialBeginTime("2024-11-18T14:59:00+08:00");
        assertEquals(java.time.Duration.ofDays(1).toMillis(), event.durationMillis());
        for (var row : bundled()) {
            if (HistoricalActivity.epoch(row.getOfficialBeginTime()) == 0
                    || HistoricalActivity.epoch(row.getOfficialEndTime()) == 0)
                assertEquals(fallback, row.durationMillis(), row.getName());
        }
    }

    @Test
    void recurringEventsRetainEveryPublishedSessionRatherThanOnlyTheFirstRun() throws Exception {
        var rows = bundled();
        for (String title : List.of("百货奇货", "秘宝迷踪", "风行迷踪", "百人一揆"))
            assertTrue(
                    rows.stream()
                            .anyMatch(
                                    row ->
                                            row.getName().contains(title)
                                                    && row.getName().contains("第二期")
                                                    && row.getOfficialBeginTime() != null
                                                    && !row.getOfficialBeginTime().isBlank()),
                    title + " must retain its second historical run");
        assertEquals(rows.size(), rows.stream().map(HistoricalActivity::getKey).distinct().count());
    }

    @Test
    void catalogueContainsEverySourcePageWithoutInventingResourceIds() throws Exception {
        var sources =
                new Gson()
                        .fromJson(
                                Files.readString(Path.of("tools/data/activity-history-source.json")),
                                JsonArray.class);
        var pages = new HashSet<String>();
        sources.forEach(row -> pages.add(row.getAsJsonObject().get("fulltext").getAsString()));
        var rows = bundled();
        var imported = new HashSet<String>();
        rows.stream()
                .filter(HistoricalActivity::isHistorical)
                .forEach(row -> imported.add(row.getSourcePage()));
        assertEquals(pages, imported);
        assertEquals(529, imported.size());
        assertEquals(
                401,
                rows.stream()
                        .mapToInt(HistoricalActivity::getActivityId)
                        .filter(id -> id > 0)
                        .distinct()
                        .count());
        for (var row : rows) {
            if (row.getActivityId() == 0) {
                assertFalse(row.hasKnownType(), row.getName());
                assertEquals(0, row.getScheduleId(), row.getName());
            }
        }
    }

    @Test
    void legacyLocalCatalogueCannotHideNewBundledRerunsOrDuplicateResourceFallbacks()
            throws Exception {
        var rows = bundled();
        var original =
                rows.stream()
                        .filter(row -> "5003-2020-10-26".equals(row.getKey()))
                        .findFirst()
                        .orElseThrow();
        var legacy = new Gson().fromJson(new Gson().toJson(original), HistoricalActivity.class);
        legacy.setName("本地自定义标题");
        legacy.setSourcePage(null);
        legacy.setCategories(null);
        legacy.setResourceMatch(null);
        var stale = new HistoricalActivity();
        stale.setKey("resource-5003");
        stale.setActivityId(5003);
        var merged = HistoricalActivityService.mergeCatalogue(rows, List.of(legacy, stale));
        assertEquals(rows.size(), merged.size());
        var custom =
                merged.stream()
                        .filter(row -> row.getKey().equals(legacy.getKey()))
                        .findFirst()
                        .orElseThrow();
        assertEquals("本地自定义标题", custom.getName());
        assertEquals(original.getSourcePage(), custom.getSourcePage());
        assertEquals(original.getCategories(), custom.getCategories());
        assertEquals(original.getResourceMatch(), custom.getResourceMatch());
        assertFalse(merged.stream().anyMatch(row -> row.getKey().equals(stale.getKey())));
        assertTrue(
                merged.stream()
                        .anyMatch(row -> row.getName().contains("百货奇货") && row.getName().contains("第九期")));
        assertEquals("「百货奇货」", original.getName(), "Merging must not mutate bundled metadata");
    }
}
