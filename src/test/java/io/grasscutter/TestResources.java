package io.grasscutter;

import java.nio.file.Files;
import java.nio.file.Path;

/** Resolve the same resource checkout in a local Gradle worker and in a mounted test container. */
final class TestResources {
    private TestResources() {}

    static Path resolve(String relative) {
        var env = System.getenv();
        for (var key : new String[] {"LUNAGC_TEST_RESOURCES", "LUNAGC_RESOURCES", "LUNAGC_RESOURCES_DIR"}) {
            String path = env.get(key);
            if (path != null && !path.isBlank()) return Path.of(path).resolve(relative);
        }
        var checkout = Path.of("resources");
        return (Files.isDirectory(checkout) ? checkout : Path.of("/resources")).resolve(relative);
    }
}
