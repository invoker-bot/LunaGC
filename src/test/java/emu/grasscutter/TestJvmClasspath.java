package emu.grasscutter;

import java.io.File;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.*;

/** Resolve the test classpath when Gradle starts the worker through a class loader. */
public final class TestJvmClasspath {
    private TestJvmClasspath() {}

    public static String forClass(Class<?> entryPoint) throws Exception {
        var paths = new LinkedHashSet<String>();
        for (ClassLoader loader = entryPoint.getClassLoader();
                loader != null;
                loader = loader.getParent()) {
            if (loader instanceof URLClassLoader urls)
                for (var url : urls.getURLs())
                    if (url.getProtocol().equals("file"))
                        paths.add(Path.of(url.toURI()).toString());
        }
        paths.add(
                Path.of(
                                entryPoint
                                        .getProtectionDomain()
                                        .getCodeSource()
                                        .getLocation()
                                        .toURI())
                        .toString());
        paths.addAll(
                List.of(
                        System.getProperty("java.class.path")
                                .split(java.util.regex.Pattern.quote(File.pathSeparator))));
        return String.join(File.pathSeparator, paths);
    }
}
