package emu.grasscutter.config;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.TestJvmClasspath;
import java.nio.file.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConfigurationFirstLoadTest {
    @Test
    void loadingConfigurationBeforeTheServerDoesNotSeeAPartialLocale(@TempDir Path dir)
            throws Exception {
        // A fresh JVM makes the static initialization order independent of other tests.
        var log = dir.resolve("bootstrap.log");
        var builder =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                                "-Dfile.encoding=UTF-8",
                                "-cp",
                                TestJvmClasspath.forClass(getClass()),
                                getClass().getName())
                        .directory(dir.toFile())
                        .redirectErrorStream(true)
                        .redirectOutput(log.toFile());
        builder.environment()
                .put(
                        "LUNAGC_RESOURCES_DIR",
                        Path.of(Grasscutter.getConfig().folderStructure.resources)
                                .toAbsolutePath()
                                .normalize()
                                .toString());
        var process = builder.start();
        try {
            assertTrue(process.waitFor(25, TimeUnit.SECONDS), "Configuration bootstrap timed out");
            var output = Files.readString(log);
            assertEquals(0, process.exitValue(), output);
            assertTrue(output.contains("BOOTSTRAP_OK"), output);
        } finally {
            if (process.isAlive()) process.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
        }
    }

    public static void main(String[] args) {
        assertNotNull(Configuration.FALLBACK_LANGUAGE);
        assertNotNull(Configuration.GAME_INFO);
        assertNotNull(Grasscutter.getLanguage());
        System.out.println("BOOTSTRAP_OK");
    }
}
