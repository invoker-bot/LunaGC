package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.server.Grid;
import java.util.*;
import org.junit.jupiter.api.Test;

class SceneGridTest {
    @Test
    void cacheKeysKeepTheSameIdentityAndDistributeAcrossBothAxes() {
        var key = new GridPosition(-149, -200, 20);
        assertEquals(key, new GridPosition(key.toString()));
        assertEquals(key.hashCode(), key.clone().hashCode());
        assertNotEquals(key, new GridPosition(-149, -200, 40));
        var hashes = new HashSet<Integer>();
        for (int x = -32; x < 32; x++) {
            for (int z = -32; z < 32; z++) {
                hashes.add(new GridPosition(x, z, 20).hashCode());
            }
        }
        // Check hash distribution instead of the running time of a specific machine.
        assertTrue(hashes.size() > 4000, "distinct hashes for 4096 cells: " + hashes.size());
    }

    @Test
    void aSecondQueryCannotChangeAnotherPlayersVisibleGroups() {
        int width = Grasscutter.getConfig().server.game.visionOptions[0].gridWidth;
        var layer = new Grid();
        layer.grid.put(new GridPosition(1, 2, width), Set.of(701));
        layer.grid.put(new GridPosition(-500, 500, width), Set.of(702));
        var first = layer.getNearbyGroups(0, new Position(width, 0, width * 2));
        assertEquals(Set.of(701), first);
        var second = layer.getNearbyGroups(0, new Position(-500 * width, 0, 500 * width));
        assertEquals(Set.of(702), second);
        assertEquals(Set.of(701), first);
    }
}
