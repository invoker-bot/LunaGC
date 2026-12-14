package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.activity.PlayerActivityData;
import emu.grasscutter.game.activity.PlayerActivityData.WatcherInfo;
import java.util.*;
import org.junit.jupiter.api.Test;

class ActivityWatcherSnapshotTest {
    private static WatcherInfo watcher(int id, int current, int total) {
        return WatcherInfo.of().watcherId(id).curProgress(current).totalProgress(total).build();
    }

    @Test
    void invalidRowsCannotHideOrDuplicateAValidWatcher() {
        var rows = new LinkedHashMap<Integer, WatcherInfo>();
        var later = watcher(19, 7, 9);
        var first = watcher(6, 4, 4);
        rows.put(19, later);
        rows.put(6, first);
        rows.put(7, watcher(6, 0, 10));
        rows.put(8, null);
        rows.put(null, watcher(41, 1, 1));
        rows.put(-2, watcher(-2, 0, 10));
        rows.put(10, watcher(10, -1, 10));
        rows.put(11, watcher(11, 1, -4));
        var copy = new LinkedHashMap<>(rows);
        var data = PlayerActivityData.of().watcherInfoMap(rows).build();
        assertEquals(List.of(first.toProto(), later.toProto()), data.getAllWatcherInfoList());
        assertEquals(copy, data.getWatcherInfoMap());
    }

    @Test
    void emptyLegacyMapsAndZeroProgressAreSafeToDisplay() {
        var data = PlayerActivityData.of().watcherInfoMap(null).build();
        assertTrue(data.getAllWatcherInfoList().isEmpty());
        assertNull(data.getWatcherInfoMap());
        var fresh = watcher(22, 0, 10);
        data.setWatcherInfoMap(Map.of(22, fresh));
        assertEquals(List.of(fresh.toProto()), data.getAllWatcherInfoList());
    }
}
