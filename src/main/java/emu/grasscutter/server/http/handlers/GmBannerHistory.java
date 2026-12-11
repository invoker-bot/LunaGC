package emu.grasscutter.server.http.handlers;

import static java.util.Map.entry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.gacha.BannerConfig;
import emu.grasscutter.game.gacha.GachaBanner;
import emu.grasscutter.utils.FileUtils;
import emu.grasscutter.utils.JsonUtils;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Pattern;

/** Reads the current banner table, bundled archive, and optional Git history for the GM console. */
final class GmBannerHistory {
    private GmBannerHistory() {}

    /**
     * Official-server banner opening times, keyed by version.
     *
     * <p>The banner table in {@code data/Banners.json} never records the official schedule: every row
     * in every revision of the file carries {@code beginTime = 0} and a sentinel {@code endTime =
     * 1924992000}, because a private server's gacha system activates a banner by sort order and
     * disabled flag, not by wall-clock windows. Nothing in the data therefore tells an operator which
     * of two banners ran first on the official server -- the question this table exists to answer.
     *
     * <p>These are the approximate first-half openings as month-granular approximations from the
     * official version calendar, not exact maintenance times, so the console always renders them with
     * a 约 marker next to the exact repository commit date. Trim them as better information arrives; a
     * value here only changes the label and the sort order of the history view, never the gacha
     * system itself. A version missing from this map is labelled with the commit date alone.
     */
    private static final Map<String, YearMonth> OFFICIAL_VERSION_START =
            Map.ofEntries(
                    entry("1.0", YearMonth.of(2020, 9)),
                    entry("1.1", YearMonth.of(2020, 11)),
                    entry("1.2", YearMonth.of(2021, 1)),
                    entry("1.3", YearMonth.of(2021, 2)),
                    entry("1.4", YearMonth.of(2021, 3)),
                    entry("1.5", YearMonth.of(2021, 4)),
                    entry("1.6", YearMonth.of(2021, 5)),
                    entry("2.0", YearMonth.of(2021, 7)),
                    entry("2.1", YearMonth.of(2021, 9)),
                    entry("2.2", YearMonth.of(2021, 10)),
                    entry("2.3", YearMonth.of(2021, 11)),
                    entry("2.4", YearMonth.of(2022, 1)),
                    entry("2.5", YearMonth.of(2022, 2)),
                    entry("2.6", YearMonth.of(2022, 3)),
                    entry("2.7", YearMonth.of(2022, 5)),
                    entry("2.8", YearMonth.of(2022, 7)),
                    entry("3.0", YearMonth.of(2022, 8)),
                    entry("3.1", YearMonth.of(2022, 9)),
                    entry("3.2", YearMonth.of(2022, 11)),
                    entry("3.3", YearMonth.of(2022, 12)),
                    entry("3.4", YearMonth.of(2023, 1)),
                    entry("3.5", YearMonth.of(2023, 3)),
                    entry("3.6", YearMonth.of(2023, 4)),
                    entry("3.7", YearMonth.of(2023, 5)),
                    entry("3.8", YearMonth.of(2023, 7)),
                    entry("4.0", YearMonth.of(2023, 8)),
                    entry("4.1", YearMonth.of(2023, 9)),
                    entry("4.2", YearMonth.of(2023, 11)),
                    entry("4.3", YearMonth.of(2023, 12)),
                    entry("4.4", YearMonth.of(2024, 1)),
                    entry("4.5", YearMonth.of(2024, 3)),
                    entry("4.6", YearMonth.of(2024, 4)),
                    entry("4.7", YearMonth.of(2024, 6)),
                    entry("4.8", YearMonth.of(2024, 7)),
                    entry("5.0", YearMonth.of(2024, 8)),
                    entry("5.1", YearMonth.of(2024, 10)),
                    entry("5.2", YearMonth.of(2024, 11)),
                    entry("5.3", YearMonth.of(2025, 1)),
                    entry("5.4", YearMonth.of(2025, 2)),
                    entry("5.5", YearMonth.of(2025, 3)),
                    entry("5.6", YearMonth.of(2025, 5)),
                    entry("5.7", YearMonth.of(2025, 6)),
                    entry("5.8", YearMonth.of(2025, 7)),
                    entry("6.0", YearMonth.of(2025, 9)),
                    entry("6.1", YearMonth.of(2025, 10)),
                    entry("6.2", YearMonth.of(2025, 12)),
                    entry("6.3", YearMonth.of(2026, 1)),
                    entry("6.4", YearMonth.of(2026, 2)),
                    entry("6.5", YearMonth.of(2026, 4)),
                    entry("6.6", YearMonth.of(2026, 5)),
                    entry("6.7", YearMonth.of(2026, 7)),
                    entry("7.0", YearMonth.of(2026, 8)),
                    entry("7.1", YearMonth.of(2026, 9)));

    /** Extracts the version a banner-table commit is for, when its message names one. */
    private static final Pattern VERSION_IN_SUBJECT = Pattern.compile("\\b(\\d+\\.\\d+)\\b");

    /** The pseudo-revision id used for the working-tree copy of the banner table. */
    static final String WORKING_REVISION = "working";

    private static final String ARCHIVE_REVISION = "archive";
    private static final String BANNER_ARCHIVE_RESOURCE = "/gm/banner-history.json";

    /**
     * scheduleIds at or above this mark disabled "official archive" rows rather than live banners.
     */
    private static final int ARCHIVE_SCHEDULE_ID_BASE = 90000;

    /** Extracts the version label from an archive row's comment, e.g. "v2.4 官服归档 - ...". */
    private static final Pattern ARCHIVE_VERSION_IN_COMMENT = Pattern.compile("v(\\d+\\.\\d+) 官服归档");

    /** A working, bundled archive, or Git revision displayed by the GM console. */
    record Revision(
            String commit, String date, String subject, List<GachaBanner> banners, boolean archive) {}

    /** Prefer editable JSON; a fresh runtime can still use the bundled TSJ defaults. */
    static JsonArray readCurrentTable(Path file) throws IOException {
        return BannerConfig.normalize(BannerConfig.read(file));
    }

    /**
     * The banner table as recorded in a git revision of {@code Banners.json}.
     *
     * <p>{@code git show <rev>:<path>} reads the path relative to the repository root, not the
     * process working directory the way a pathspec after {@code --} does, so the path has to be
     * resolved against the root first.
     */
    private static JsonArray readBannerTableFromGit(Path dataDir, String commit, String rootPath)
            throws Exception {
        String raw = git(dataDir, "show", "--end-of-options", commit + ":" + rootPath);
        return BannerConfig.normalize(JsonUtils.decode(raw, JsonArray.class));
    }

    private static String repoRelativeBannerPath(Path file) throws Exception {
        Path directory = file.getParent().toRealPath();
        Path repoRoot = Path.of(git(directory, "rev-parse", "--show-toplevel").trim()).toRealPath();
        // Git emits canonical paths, including expanded directory aliases on Windows.
        return repoRoot.relativize(directory.resolve(file.getFileName()))
                .toString().replace('\\', '/');
    }

    static JsonArray readRevision(Path file, String revision) throws Exception {
        if (WORKING_REVISION.equals(revision)) return readCurrentTable(file);
        if (ARCHIVE_REVISION.equals(revision)) return mergeArchive(readCurrentTable(file));
        return readBannerTableFromGit(file.getParent(), revision, repoRelativeBannerPath(file));
    }

    /** The current table comes first, followed by the bundled archive and distinct Git revisions. */
    static List<Revision> load(Path file) throws Exception {
        Path dataDir = file.getParent();

        var tables = new ArrayList<Revision>();
        var seen = new HashSet<String>();

        // Separate live rows from disabled archive templates. The archive version lives in the
        // comment string, which GachaBanner does not keep.
        var workingRows = new ArrayList<GachaBanner>();
        var archiveByVersion = new TreeMap<String, List<GachaBanner>>(GmBannerHistory::compareVersions);
        var currentRows = readCurrentTable(file);
        for (JsonElement el : currentRows) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            GachaBanner banner;
            try {
                banner = JsonUtils.decode(el, GachaBanner.class);
            } catch (Exception e) {
                continue; // A row this build cannot map is left out, same as for a git revision.
            }
            if (banner == null) continue;
            if (!isArchiveRow(obj, banner)) workingRows.add(banner);
        }
        // The bundled catalogue also works for existing Docker volumes with an older live table.
        // Reading it never changes that table or the currently enabled banners.
        for (JsonElement el : mergeArchive(currentRows)) {
            JsonObject obj = el.getAsJsonObject();
            var banner = JsonUtils.decode(el, GachaBanner.class);
            archiveByVersion
                    .computeIfAbsent(archiveRowVersion(obj, banner), k -> new ArrayList<>())
                    .add(banner);
        }

        // The table the operator is looking at right now, so a live edit sits at the top of the list
        // rather than being hidden behind the last commit.
        addHistoryRevision(tables, seen, WORKING_REVISION, "", "当前工作区", workingRows, false);

        // Each version becomes its own entry in the history list, newest first, so the page can show
        // "this is what version 2.4 ran" without the operator having to scroll one giant table.
        for (var entry : archiveByVersion.descendingMap().entrySet()) {
            addHistoryRevision(
                    tables,
                    seen,
                    ARCHIVE_REVISION,
                    "",
                    "官服归档 · Version " + entry.getKey(),
                    entry.getValue(),
                    true);
        }

        // NUL delimits records and the unit separator delimits fields inside each record.
        String rootPath;
        String log;
        try {
            rootPath = repoRelativeBannerPath(file);
            log =
                    git(dataDir, "log", "-z", "--format=%H%x1f%cs%x1f%s", "--",
                            file.getFileName().toString());
        } catch (Exception e) {
            // Git is optional in a runtime image. Keep the current table and bundled archive.
            Grasscutter.getLogger().debug("Banner commit history is unavailable: {}", e.getMessage());
            return tables;
        }
        for (String record : log.split("\u0000")) {
            if (record.isBlank()) continue;
            String[] parts = record.split("\u001f", 3);
            if (parts.length < 3) continue;
            String sha = parts[0];
            String date = parts[1];
            String subject = parts[2];
            try {
                addHistoryRevision(
                        tables,
                        seen,
                        sha.substring(0, 7),
                        date,
                        subject,
                        readBannerTableFromGit(dataDir, sha, rootPath));
            } catch (Exception e) {
                // A commit whose table no longer parses is skipped rather than failing the walk;
                // the rows this build does not model are still listed in the live view.
                Grasscutter.getLogger().debug("Skipping banner table at {}: {}", sha, e.getMessage());
            }
        }

        return tables;
    }

    /** Local archive edits override bundled templates without changing enabled live rows. */
    private static JsonArray mergeArchive(JsonArray currentRows) throws IOException {
        var bundled =
                JsonUtils.decode(
                        new String(FileUtils.readResource(BANNER_ARCHIVE_RESOURCE), StandardCharsets.UTF_8),
                        JsonArray.class);
        var rows = new LinkedHashMap<Integer, JsonObject>();
        for (var table : List.of(bundled, currentRows)) {
            for (var el : table) {
                if (!el.isJsonObject()) continue;
                var obj = el.getAsJsonObject();
                var banner = JsonUtils.decode(el, GachaBanner.class);
                if (banner != null && isArchiveRow(obj, banner)) rows.put(banner.getScheduleId(), obj);
            }
        }
        var result = new JsonArray();
        rows.values().forEach(result::add);
        return result;
    }

    /**
     * Parses a raw table and appends it, unless an earlier revision already had the identical rows.
     */
    private static void addHistoryRevision(
            List<Revision> tables,
            Set<String> seen,
            String commit,
            String date,
            String subject,
            JsonArray raw) {
        var banners = new ArrayList<GachaBanner>();
        for (JsonElement el : raw) {
            if (!el.isJsonObject()) continue;
            try {
                GachaBanner banner = JsonUtils.decode(el, GachaBanner.class);
                if (banner != null) banners.add(banner);
            } catch (Exception ignored) {
                // A row this build cannot map is left out of the history list, but does not stop it.
            }
        }
        addHistoryRevision(tables, seen, commit, date, subject, banners, false);
    }

    /**
     * Appends a decoded table, unless an earlier revision already had the identical rows. Archive
     * revisions use {@code ARCHIVE_REVISION} so re-runs resolve the bundled and local templates
     * without requiring Git in the runtime image.
     */
    private static void addHistoryRevision(
            List<Revision> tables,
            Set<String> seen,
            String commit,
            String date,
            String subject,
            List<GachaBanner> banners,
            boolean archive) {
        // Dedupe on the rendered rows: the fingerprint is the schedule ids and UP items, which is
        // what the operator is comparing between revisions anyway.
        String fingerprint = bannerFingerprint(banners);
        if (!seen.add(fingerprint)) return;

        tables.add(new Revision(commit, date, subject, List.copyOf(banners), archive));
    }

    /**
     * True when a row is still a disabled archive entry. The schedule id marks the archive range, and
     * the disabled flag separates those from a row the operator has re-run out of the archive: a
     * re-run keeps its schedule id but drops the flag, and the gacha system then loads it, so the
     * live list has to show it.
     */
    static boolean isArchivedBanner(GachaBanner banner) {
        return banner.getScheduleId() >= ARCHIVE_SCHEDULE_ID_BASE && banner.isDisabled();
    }

    private static boolean isArchiveRow(JsonObject obj, GachaBanner banner) {
        if (banner.getScheduleId() < ARCHIVE_SCHEDULE_ID_BASE) return false;
        return Boolean.TRUE.equals(
                obj.has("disabled") && obj.get("disabled").isJsonPrimitive()
                        ? obj.get("disabled").getAsBoolean()
                        : banner.isDisabled());
    }

    /**
     * The version an archive row belongs to. The comment names it directly; the schedule id carries
     * the same encoding as a fallback for rows edited by hand.
     */
    private static String archiveRowVersion(JsonObject obj, GachaBanner banner) {
        if (obj.has("comment") && obj.get("comment").isJsonPrimitive()) {
            var m = ARCHIVE_VERSION_IN_COMMENT.matcher(obj.get("comment").getAsString());
            if (m.find()) return m.group(1);
        }
        int packed = (banner.getScheduleId() - ARCHIVE_SCHEDULE_ID_BASE) / 100;
        return (packed / 100) + "." + (packed % 100);
    }

    /** Orders version labels numerically, so "7.0" sorts after "6.7" and "10.0" after "9.9". */
    private static int compareVersions(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        for (int i = 0; i < Math.max(pa.length, pb.length); i++) {
            int va = i < pa.length ? Integer.parseInt(pa[i]) : 0;
            int vb = i < pb.length ? Integer.parseInt(pb[i]) : 0;
            if (va != vb) return Integer.compare(va, vb);
        }
        return 0;
    }

    /** A short identity for a table, so a commit that carried the file unchanged appears once. */
    private static String bannerFingerprint(List<GachaBanner> banners) {
        var sb = new StringBuilder();
        for (GachaBanner b : banners) {
            sb.append(b.getScheduleId()).append(':').append(effectiveGachaType(b)).append(':');
            sb.append(b.getRateUpItems5() == null ? "" : Arrays.toString(b.getRateUpItems5()));
            sb.append(b.getRateUpItems4() == null ? "" : Arrays.toString(b.getRateUpItems4()));
            sb.append('|');
        }
        return sb.toString();
    }

    /** The version a commit's subject names, or "" when it names none. */
    static String versionOf(String subject) {
        if (subject == null || subject.isBlank()) return "";
        var m = VERSION_IN_SUBJECT.matcher(subject);
        return m.find() ? m.group(1) : "";
    }

    /**
     * The official opening month for the version a subject names, or "" when it is not in the table.
     */
    static String officialStartLabel(String subject) {
        YearMonth ym = OFFICIAL_VERSION_START.get(versionOf(subject));
        return ym != null ? ym.toString() : "";
    }

    /** The official opening month as a sort key, unknowns last. */
    static int officialStartOrder(String version) {
        YearMonth ym = OFFICIAL_VERSION_START.getOrDefault(version, YearMonth.of(1900, 1));
        return (ym.getYear() - 1900) * 12 + ym.getMonthValue();
    }

    /**
     * Runs git in the data directory. Throws when git is missing or exits non-zero, so callers can
     * degrade to the working copy with one catch.
     */
    private static String git(Path dir, String... args) throws Exception {
        var cmd = new ArrayList<String>(args.length + 1);
        cmd.add("git");
        cmd.addAll(Arrays.asList(args));
        var pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(false);
        var proc = pb.start();
        String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        String err = new String(proc.getErrorStream().readAllBytes(), StandardCharsets.UTF_8);
        int code = proc.waitFor();
        if (code != 0) {
            throw new IllegalStateException("git exited " + code + ": " + err.trim());
        }
        return out;
    }

    /**
     * The gacha type that takes effect, since Gson never calls {@code onLoad()}: a row deserialised
     * straight from JSON keeps the class default of -1 when it does not state one, and the banner
     * type carries the real value for that case.
     */
    static int effectiveGachaType(GachaBanner banner) {
        if (banner.getGachaType() >= 0) return banner.getGachaType();
        return banner.getBannerType() != null ? banner.getBannerType().gachaType : -1;
    }
}
