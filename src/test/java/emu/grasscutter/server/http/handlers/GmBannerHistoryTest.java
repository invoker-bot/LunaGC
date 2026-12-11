package emu.grasscutter.server.http.handlers;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GmBannerHistoryTest {
    @TempDir Path directory;

    @BeforeAll
    static void initializeConfiguration() throws Exception {
        // FileUtils and Grasscutter refer to each other during static initialization.
        Class.forName("emu.grasscutter.Grasscutter");
    }

    private Path table(String json) throws Exception {
        Path file = directory.resolve("Banners.json");
        Files.writeString(file, json);
        return file;
    }

    @Test
    void archiveRemainsAvailableWithoutGitCheckout() throws Exception {
        Path file = table("[]");
        var history = GmBannerHistory.load(file);
        var archives = history.stream().filter(GmBannerHistory.Revision::archive).toList();
        assertTrue(archives.size() >= 52);
        assertTrue(archives.stream().anyMatch(t -> t.subject().endsWith("Version 1.0")));
        assertTrue(archives.stream().anyMatch(t -> t.subject().endsWith("Version 7.0")));
        assertTrue(archives.stream().allMatch(t -> t.commit().equals("archive")));
        assertTrue(archives.stream().mapToInt(t -> t.banners().size()).sum() >= 290);
        assertEquals("[]", Files.readString(file));
    }

    @Test
    void freshRuntimeWithoutJsonStillListsDefaultsAndArchive() throws Exception {
        Path file = directory.resolve("Banners.json");
        var history = GmBannerHistory.load(file);
        assertFalse(history.get(0).banners().isEmpty());
        assertTrue(history.stream().filter(GmBannerHistory.Revision::archive).count() >= 52);
        assertFalse(Files.exists(file));
    }

    @Test
    void localArchiveTemplateOverridesBundledRowWithoutDuplicates() throws Exception {
        Path file = table("[]");
        var archive = GmBannerHistory.readRevision(file, "archive");
        var template = archive.get(0).getAsJsonObject().deepCopy();
        template.addProperty("comment", "Local official archive Version 1.0");
        template.addProperty("costItemId", 224);
        Files.writeString(file, "[" + template + "]");
        var merged = GmBannerHistory.readRevision(file, "archive");
        assertEquals(archive.size(), merged.size());
        var selected =
                StreamSupport.stream(merged.spliterator(), false)
                        .map(e -> e.getAsJsonObject())
                        .filter(e -> e.get("scheduleId").equals(template.get("scheduleId")))
                        .toList();
        assertEquals(1, selected.size());
        assertEquals(224, selected.get(0).get("costItemId").getAsInt());
    }

    @Test
    void enabledRerunDoesNotReplaceItsHistoricalTemplate() throws Exception {
        Path file = table("[]");
        var original = GmBannerHistory.readRevision(file, "archive").get(0).getAsJsonObject().deepCopy();
        var live = original.deepCopy();
        live.addProperty("disabled", false);
        live.addProperty("beginTime", 123);
        Files.writeString(file, "[" + live + "]");
        var history = GmBannerHistory.load(file);
        assertEquals(1, history.get(0).banners().size());
        assertFalse(history.get(0).archive());
        var archive = GmBannerHistory.readRevision(file, "archive");
        var archived =
                StreamSupport.stream(archive.spliterator(), false)
                        .map(e -> e.getAsJsonObject())
                        .filter(e -> e.get("scheduleId").equals(original.get("scheduleId")))
                        .findFirst()
                        .orElseThrow();
        assertEquals(JsonParser.parseString(original.toString()), archived);
    }

    @Test
    void gitHistoryKeepsTheCommittedTableSeparateFromTheCurrentTable() throws Exception {
        git("init", "--quiet");
        Path file = Files.createDirectory(directory.resolve("data")).resolve("Banners.json");
        Files.writeString(file, "[{\"scheduleId\":1020,\"gachaType\":301}]");
        git("add", "--", "data/Banners.json");
        git("commit", "--quiet", "-m", "Card pool 7.0");
        String revision = git("rev-parse", "--short=7", "HEAD");

        String current = "[{\"scheduleId\":1021,\"gachaType\":301}]";
        Files.writeString(file, current);
        var history = GmBannerHistory.load(file);

        assertEquals("working", history.get(0).commit());
        assertEquals(1021, history.get(0).banners().get(0).getScheduleId());
        var committed =
                history.stream().filter(row -> row.commit().equals(revision)).findFirst().orElseThrow();
        assertEquals("Card pool 7.0", committed.subject());
        assertEquals(1020, committed.banners().get(0).getScheduleId());
        assertEquals(
                1020,
                GmBannerHistory.readRevision(file, revision)
                        .get(0)
                        .getAsJsonObject()
                        .get("scheduleId")
                        .getAsInt());
        assertEquals(current, Files.readString(file));
    }

    private String git(String... arguments) throws Exception {
        var command = new ArrayList<>(List.of(
                "git",
                "-c", "user.name=Banner history test",
                "-c", "user.email=tests@example.invalid",
                "-c", "commit.gpgsign=false",
                "-c", "core.hooksPath=" + directory.resolve("empty-hooks")));
        command.addAll(List.of(arguments));
        var process =
                new ProcessBuilder(command).directory(directory.toFile()).redirectErrorStream(true).start();
        var output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertEquals(0, process.waitFor(), output);
        return output.strip();
    }

    @Test
    void version71ArchiveIncludesBothNewCharactersAndTheirWeaponWish() throws Exception {
        Path file = table("[]");
        var revision =
                GmBannerHistory.load(file).stream()
                        .filter(t -> t.archive() && t.subject().endsWith("Version 7.1"))
                        .findFirst()
                        .orElseThrow();
        assertEquals(3, revision.banners().size());
        var vesna =
                revision.banners().stream()
                        .filter(b -> b.getScheduleId() == 160100)
                        .findFirst()
                        .orElseThrow();
        var vodyanitsa =
                revision.banners().stream()
                        .filter(b -> b.getScheduleId() == 160101)
                        .findFirst()
                        .orElseThrow();
        var weapons =
                revision.banners().stream()
                        .filter(b -> b.getScheduleId() == 160102)
                        .findFirst()
                        .orElseThrow();
        assertArrayEquals(new int[] {4143}, vesna.getRateUpItems5());
        assertArrayEquals(new int[] {4140}, vodyanitsa.getRateUpItems5());
        assertEquals("首期", vesna.getPhase());
        assertEquals("首期", vodyanitsa.getPhase());
        assertEquals("首期", weapons.getPhase());
        assertArrayEquals(new int[] {1039, 1076, 1036}, vesna.getRateUpItems4());
        assertArrayEquals(vesna.getRateUpItems4(), vodyanitsa.getRateUpItems4());
        assertArrayEquals(new int[] {11522, 14524}, weapons.getRateUpItems5());
        assertArrayEquals(new int[] {11437, 14437, 15437, 12401, 13401}, weapons.getRateUpItems4());
        assertTrue(revision.banners().stream().allMatch(b -> b.isDisabled() && b.getCostItem() == 223));
        assertEquals("[]", Files.readString(file), "Collecting a new wish must not activate it");
    }
}
