package io.grasscutter;

import emu.grasscutter.BuildConfig;
import java.util.HexFormat;

/** Independent protocol fixtures. Never calculate expected IDs or bytes from generated classes. */
public final class ClientWire {
    private ClientWire() {}

    public static final boolean V72 = switch (BuildConfig.VERSION) {
        case "7.1.0" -> false;
        case "7.2.0" -> true;
        default -> throw new AssertionError("Missing wire fixtures for " + BuildConfig.VERSION);
    };

    public static int forVersion(int v71, int v72) {
        return V72 ? v72 : v71;
    }

    public static String forVersion(String v71, String v72) {
        return V72 ? v72 : v71;
    }

    public static byte[] fixture(String v71, String v72) {
        return HexFormat.of().parseHex(V72 ? v72 : v71);
    }
}
