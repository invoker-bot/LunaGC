package emu.grasscutter.server.http.handlers;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.*;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.activity.ActivityData;
import emu.grasscutter.game.activity.ActivityManager;
import emu.grasscutter.server.game.GameServer;
import io.javalin.Javalin;
import java.io.File;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** A separate JVM owns FileUtils' static data root, so real HTTP writes never reach user data. */
class GmActivityScheduleApiTest {
    @TempDir Path directory;

    @Test
    void realHttpCalendarEditsPersistBothDatesAndKeepTheSameProgressIdentity() throws Exception {
        var classpath = new LinkedHashSet<String>();
        classpath.add(
                Path.of(getClass().getProtectionDomain().getCodeSource().getLocation().toURI()).toString());
        classpath.add(
                Path.of(ActivityManager.class.getProtectionDomain().getCodeSource().getLocation().toURI())
                        .toString());
        for (var loader = getClass().getClassLoader(); loader != null; loader = loader.getParent())
            if (loader instanceof URLClassLoader urls)
                for (var url : urls.getURLs())
                    if (url.getProtocol().equals("file")) classpath.add(Path.of(url.toURI()).toString());
        // Gradle can use a module classloader rather than URLClassLoader on newer JDKs.
        for (var roots = getClass().getClassLoader().getResources(""); roots.hasMoreElements(); ) {
            var url = roots.nextElement();
            if (url.getProtocol().equals("file")) classpath.add(Path.of(url.toURI()).toString());
        }
        for (var manifests = getClass().getClassLoader().getResources("META-INF/MANIFEST.MF");
                manifests.hasMoreElements(); ) {
            var url = manifests.nextElement();
            if (url.openConnection() instanceof JarURLConnection jar)
                classpath.add(Path.of(jar.getJarFileURL().toURI()).toString());
        }
        assertTrue(classpath.size() > 2, "The child must have production dependencies");
        Files.createDirectories(directory.resolve("data"));
        for (String folder : List.of("BinOutput", "ExcelBinOutput", "Server", "ScriptSceneData"))
            Files.createDirectories(directory.resolve("resources").resolve(folder));
        Files.writeString(directory.resolve("data/ActivityConfig.json"), "[]");
        var output = directory.resolve("http-test.log");
        var builder =
                new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-cp",
                        String.join(File.pathSeparator, classpath),
                        Bootstrap.class.getName());
        builder.directory(directory.toFile()).redirectErrorStream(true).redirectOutput(output.toFile());
        for (String key : List.of("LUNAGC_RESOURCES_DIR", "LUNAGC_MONGO_URI", "LUNAGC_PUBLIC_ADDRESS"))
            builder.environment().remove(key);
        var process = builder.start();
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "Isolated HTTP test timed out");
            assertEquals(
                    0,
                    process.exitValue(),
                    () -> {
                        try {
                            return Files.readString(output);
                        } catch (Exception failure) {
                            return failure.toString();
                        }
                    });
        } finally {
            if (process.isAlive()) process.destroyForcibly();
        }
    }

    public static class Bootstrap {
        public static void main(String[] ignored) throws Exception {
            Class.forName("emu.grasscutter.Grasscutter");
            Grasscutter.setRunModeOverride(Grasscutter.ServerRunMode.DISPATCH_ONLY);
            var server = new GameServer();
            var players = GameServer.class.getDeclaredField("players");
            players.setAccessible(true);
            players.set(server, new ConcurrentHashMap<>());
            var globalServer = Grasscutter.class.getDeclaredField("gameServer");
            globalServer.setAccessible(true);
            globalServer.set(null, server);
            // A general handler is sufficient to exercise real scheduling, storage and transport.
            GameData.getActivityDataMap()
                    .put(
                            5001,
                            new Gson()
                                    .fromJson(
                                            "{activityId:5001,activityType:'NEW_ACTIVITY_GENERAL'}", ActivityData.class));
            GameData.getActivityDataMap().get(5001).onLoad();
            Configuration.SERVER.gm.accessToken = "activity-test";
            Configuration.SERVER.gm.loopbackOnly = true;
            var client = HttpClient.newHttpClient();
            try (var app = Javalin.create(c -> c.jsonMapper(new io.javalin.json.JavalinGson()))) {
                new GmHandler().applyRoutes(app);
                app.start(0);
                String base = "http://127.0.0.1:" + app.port() + "/gm/api/activities";
                long now = System.currentTimeMillis() / 1000, begin = now + 86400, end = begin + 604800;
                var request = new JsonObject();
                request.addProperty("key", "5001-2020-10-12");
                request.addProperty("action", "schedule");
                request.addProperty("beginTime", begin);
                request.addProperty("endTime", end);
                var rejected =
                        client.send(
                                HttpRequest.newBuilder(URI.create(base))
                                        .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(rejected.statusCode() == 403, "scheduling requires GM authentication");
                var created = post(client, base, request, 200);
                int scheduleId = created.get("scheduleId").getAsInt();
                check(
                        scheduleId > 0 && created.get("status").getAsString().equals("upcoming"),
                        "future schedule is armed");
                check(
                        created.get("beginTime").getAsLong() == begin
                                && created.get("endTime").getAsLong() == end,
                        "both dates returned");
                var path = Path.of("data/ActivityConfig.json");
                check(
                        Files.readString(path).contains("5001-2020-10-12"),
                        "schedule saved in the isolated data root");
                request.addProperty("action", "reschedule");
                request.addProperty("beginTime", begin + 3600);
                request.addProperty("endTime", end + 7200);
                var moved = post(client, base, request, 200);
                check(
                        moved.get("scheduleId").getAsInt() == scheduleId,
                        "calendar edit preserves progress identity");
                check(
                        moved.get("beginTime").getAsLong() == begin + 3600,
                        "opening date is not silently ignored");
                String saved = Files.readString(path);
                request.addProperty("endTime", begin);
                post(client, base, request, 400);
                check(
                        saved.equals(Files.readString(path)),
                        "invalid dates cannot replace the persisted schedule");
                request.addProperty("action", "disable");
                post(client, base, request, 200);
                request.addProperty("action", "enable");
                var resumed = post(client, base, request, 200);
                check(
                        resumed.get("scheduleId").getAsInt() == scheduleId,
                        "disable/resume preserves progress identity");
                ActivityManager.installConfiguration(new ActivityManager.Configuration(Map.of(), Map.of()));
                ActivityManager.loadActivityConfigData();
                var get =
                        client.send(
                                HttpRequest.newBuilder(URI.create(base))
                                        .header("Authorization", "Bearer activity-test")
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(get.statusCode() == 200, "catalogue available after config reload");
                var catalogue = JsonParser.parseString(get.body()).getAsJsonObject();
                check(
                        catalogue.getAsJsonObject("coverage").get("historicalSessions").getAsInt() == 529,
                        "all source sessions are returned by real HTTP");
                var rows = catalogue.getAsJsonArray("activities");
                var row =
                        java.util.stream.StreamSupport.stream(rows.spliterator(), false)
                                .map(JsonElement::getAsJsonObject)
                                .filter(r -> r.get("key").getAsString().equals("5001-2020-10-12"))
                                .findFirst()
                                .orElseThrow();
                check(
                        row.get("beginTime").getAsLong() == begin + 3600
                                && row.get("endTime").getAsLong() == end + 7200,
                        "calendar window survives reload");
                check(
                        row.get("status").getAsString().equals("upcoming"),
                        "catalogue distinguishes future schedules");
                var unmatched =
                        java.util.stream.StreamSupport.stream(rows.spliterator(), false)
                                .map(JsonElement::getAsJsonObject)
                                .filter(r -> r.get("activityId").getAsInt() == 0)
                                .findFirst()
                                .orElseThrow();
                check(
                        !unmatched.get("canEnable").getAsBoolean(),
                        "unmatched historical sessions remain read-only");
                check(
                        unmatched.get("historical").getAsBoolean()
                                && unmatched.has("categories")
                                && unmatched.has("resourceMatch"),
                        "resource matching and provenance metadata are returned");
                saved = Files.readString(path);
                request.addProperty("key", unmatched.get("key").getAsString());
                request.addProperty("endTime", end + 7200);
                for (String action : List.of("enable", "schedule", "rerun")) {
                    request.addProperty("action", action);
                    var invalid = post(client, base, request, 400);
                    check(
                            invalid.get("message").getAsString().contains("尚未匹配"),
                            "unmatched session cannot be enabled");
                    check(
                            saved.equals(Files.readString(path)),
                            "unmatched session must not alter persisted schedules");
                }
                // Simulate an older deployment that scheduled a resource-only entry before a history
                // binding existed.
                Files.writeString(path, saved.replace("5001-2020-10-12", "resource-5001"));
                ActivityManager.installConfiguration(new ActivityManager.Configuration(Map.of(), Map.of()));
                ActivityManager.loadActivityConfigData();
                var legacyGet =
                        client.send(
                                HttpRequest.newBuilder(URI.create(base))
                                        .header("Authorization", "Bearer activity-test")
                                        .build(),
                                HttpResponse.BodyHandlers.ofString());
                check(legacyGet.statusCode() == 200, "legacy resource schedule remains readable");
                var legacyRows =
                        JsonParser.parseString(legacyGet.body()).getAsJsonObject().getAsJsonArray("activities");
                var legacyRow =
                        java.util.stream.StreamSupport.stream(legacyRows.spliterator(), false)
                                .map(JsonElement::getAsJsonObject)
                                .filter(r -> r.get("key").getAsString().equals("resource-5001"))
                                .findFirst()
                                .orElseThrow();
                check(
                        legacyRow.get("scheduleId").getAsInt() == scheduleId,
                        "upgrading the catalogue cannot orphan existing resource schedules");
                check(
                        !legacyRow.get("historical").getAsBoolean(),
                        "compatibility entry is separate from historical coverage");
                request.addProperty("key", "resource-5001");
                request.addProperty("action", "reschedule");
                var legacyMoved = post(client, base, request, 200);
                check(
                        legacyMoved.get("scheduleId").getAsInt() == scheduleId,
                        "legacy schedule remains editable without resetting progress identity");
            }
        }

        private static JsonObject post(HttpClient client, String base, JsonObject request, int expected)
                throws Exception {
            var response =
                    client.send(
                            HttpRequest.newBuilder(URI.create(base))
                                    .header("Authorization", "Bearer activity-test")
                                    .header("Content-Type", "application/json")
                                    .POST(HttpRequest.BodyPublishers.ofString(request.toString()))
                                    .build(),
                            HttpResponse.BodyHandlers.ofString());
            check(
                    response.statusCode() == expected, "expected HTTP " + expected + ": " + response.body());
            return JsonParser.parseString(response.body()).getAsJsonObject();
        }

        private static void check(boolean valid, String message) {
            if (!valid) throw new IllegalStateException(message);
        }
    }
}
