package emu.grasscutter.game.activity;

import java.time.*;
import java.util.List;
import lombok.Data;

/** One historical event session, optionally tied to a verified client resource record. */
@Data
public class HistoricalActivity {
    private String key;
    private int activityId;
    private int activityType;
    private int scheduleId;
    private String typeName;
    private String name;
    private String version;
    private String officialBeginTime;
    private String officialEndTime;
    private String officialBeginDescription;
    private String officialEndDescription;
    private String sourceUrl;
    private String sourcePage;
    private List<String> categories = List.of();
    private String resourceMatch;
    private List<Integer> candidateActivityIds = List.of();

    public boolean isHistorical() {
        return sourceUrl != null && !sourceUrl.isBlank();
    }

    public List<String> getCategories() {
        return categories == null ? List.of() : categories;
    }

    public List<Integer> getCandidateActivityIds() {
        return candidateActivityIds == null ? List.of() : candidateActivityIds;
    }

    public void inheritSourceMetadata(HistoricalActivity original) {
        if (sourcePage == null || sourcePage.isBlank()) sourcePage = original.sourcePage;
        if (resourceMatch == null || resourceMatch.isBlank()) resourceMatch = original.resourceMatch;
        if (getCategories().isEmpty()) categories = original.getCategories();
        if (getCandidateActivityIds().isEmpty())
            candidateActivityIds = original.getCandidateActivityIds();
    }

    public boolean hasKnownType() {
        return activityType > 0 || "NEW_ACTIVITY_GENERAL".equals(typeName);
    }

    public static long epoch(String value) {
        if (value == null || value.isBlank()) return 0;
        return value.length() == 10
                ? LocalDate.parse(value).atStartOfDay(ZoneOffset.ofHours(8)).toEpochSecond()
                : OffsetDateTime.parse(value).toEpochSecond();
    }

    public long durationMillis() {
        long begin = epoch(officialBeginTime), end = epoch(officialEndTime);
        var duration = begin != 0 && end != 0 ? (end - begin) * 1000 : 0;
        return duration > 0 ? duration : Duration.ofDays(7).toMillis();
    }
}
