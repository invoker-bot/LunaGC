package io.grasscutter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import emu.grasscutter.config.ConfigContainer;
import org.junit.jupiter.api.Test;

class RuntimeEnvironmentOverrideTest {
    @Test
    void localNameLoginIsExplicitAndIncompatibleWithARemoteAddressOrRealPasswords() {
        var config = new ConfigContainer();
        config.applyLocalLoginOverride(null);
        config.applyLocalLoginOverride("");
        assertFalse(config.account.allowsRegistration());
        config.applyPublicAddressOverride("game.example.com");
        assertThrows(IllegalArgumentException.class, () -> config.applyLocalLoginOverride("1"));
        config.applyPublicAddressOverride("127.0.0.1");
        config.account.EXPERIMENTAL_RealPassword = true;
        assertThrows(IllegalArgumentException.class, () -> config.applyLocalLoginOverride("1"));
        config.account.EXPERIMENTAL_RealPassword = false;
        config.applyLocalLoginOverride("1");
        assertTrue(config.account.localNameLogin);
        assertTrue(config.account.allowsRegistration());
        assertFalse(config.account.autoCreate);
    }

    @Test
    void dockerOverridesBothDatabaseConnectionsAndAdvertisedAddresses() {
        var config = new ConfigContainer();
        config.databaseInfo.server.connectionUri = "mongodb://dispatch-old:27017";
        config.databaseInfo.game.connectionUri = "mongodb://game-old:27017";
        config.server.http.accessAddress = "dispatch-old.example";
        config.server.game.accessAddress = "game-old.example";

        config.applyDatabaseUriOverride(" mongodb://mongo:27017 ");
        config.applyPublicAddressOverride(" game.example.com ");

        assertEquals("mongodb://mongo:27017", config.databaseInfo.server.connectionUri);
        assertEquals("mongodb://mongo:27017", config.databaseInfo.game.connectionUri);
        assertEquals("game.example.com", config.server.http.accessAddress);
        assertEquals("game.example.com", config.server.game.accessAddress);
    }

    @Test
    void dockerCanAdvertisePublishedPortsWhileKeepingInternalListeners() {
        var config = new ConfigContainer();
        config.server.http.bindPort = 8088;
        config.server.game.bindPort = 22101;
        config.applyPublicPortOverrides("18072", " 22172 ");
        assertEquals(18072, config.server.http.accessPort);
        assertEquals(22172, config.server.game.accessPort);
        assertEquals(8088, config.server.http.bindPort);
        assertEquals(22101, config.server.game.bindPort);
        assertThrows(IllegalArgumentException.class, () -> config.applyPublicPortOverrides(null, "65536"));
    }

    @Test
    void missingOverridesKeepSavedConfiguration() {
        var config = new ConfigContainer();
        config.databaseInfo.game.connectionUri = "mongodb://saved:27017";
        config.server.game.accessAddress = "saved.example.com";

        config.applyDatabaseUriOverride(null);
        config.applyPublicAddressOverride(" ");

        assertEquals("mongodb://saved:27017", config.databaseInfo.game.connectionUri);
        assertEquals("saved.example.com", config.server.game.accessAddress);
    }
}
