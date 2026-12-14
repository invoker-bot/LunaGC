package emu.grasscutter.game.dailytask;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;

import org.junit.jupiter.api.*;

import java.time.*;
import java.util.*;

class DailyTaskDayQuotaTest {
    TimeZone originalZone;

    static Instant time(String text) {
        return OffsetDateTime.parse(text).toInstant();
    }

    static class Manager extends DailyTaskManager {
        transient Instant now;
        int saves;

        @Override
        protected Instant generationNow() {
            return now;
        }

        @Override
        public void save() {
            saves++;
        }
    }

    Manager stored(int date, int tasks) {
        var manager =
                new Gson()
                        .fromJson(
                                "{\"lastGenerationDate\":"
                                        + date
                                        + ",\"scoreRewardTaken\":true,\"dailyTasks\":[]}",
                                Manager.class);
        var player = new Player();
        player.getOpenStates().put(4510, 1);
        manager.setPlayer(player);
        for (int i = 0; i < tasks; i++) manager.getDailyTasks().add(new DailyTask());
        return manager;
    }

    @BeforeEach
    void setup() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
        originalZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    @AfterEach
    void restore() {
        TimeZone.setDefault(originalZone);
    }

    @Test
    void currentCommissionSetIsPreservedBeforeFour() {
        var manager = stored(20261009, 4);
        manager.now = time("2026-10-10T03:59:59+08:00");
        assertEquals(4, manager.ensureDailyTasksForToday());
        assertEquals(20261009, manager.getLastGenerationDate());
        assertTrue(manager.isScoreRewardTaken());
        assertEquals(0, manager.saves);
    }

    @Test
    void commissionRequiresAPlayerNearTheGroupInTheSameScene() {
        var beach = new Player();
        var nearby = new Player();
        var pos = new Position(100, 120, 250);
        nearby.getPosition().set(pos);
        assertFalse(DailyTaskManager.hasNearbyPlayer(List.of(), pos));
        assertFalse(DailyTaskManager.hasNearbyPlayer(List.of(beach), pos));
        assertFalse(DailyTaskManager.hasNearbyPlayer(List.of(nearby), null));
        assertTrue(DailyTaskManager.hasNearbyPlayer(List.of(beach, nearby), pos));
    }

    @Test
    void locked72PlayerKeepsOldTasksDormantWithoutConsumingTheDay() {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var player = new Player();
        var manager = stored(0, 4);
        manager.now = time("2026-10-10T12:00:00+08:00");
        manager.setPlayer(player);
        assertEquals(0, manager.ensureDailyTasksForToday());
        assertEquals(0, manager.resetDailyTasksForNewDay(manager.now));
        assertEquals(0, manager.getLastGenerationDate());
        assertEquals(4, manager.getDailyTasks().size());
        assertEquals(0, manager.saves);
        player.getOpenStates().put(4510, 1);
        assertEquals(4, manager.ensureDailyTasksForToday());
        assertEquals(20261010, manager.getLastGenerationDate());
        assertEquals(1, manager.saves);
        assertTrue(manager.isScoreRewardTaken());
    }

    @Test
    void dateFreeLegacySetIsStampedWithTheGameDayWithoutRerolling() {
        var manager = stored(0, 4);
        manager.now = time("2026-10-10T03:59:59+08:00");
        assertEquals(4, manager.ensureDailyTasksForToday());
        assertEquals(20261009, manager.getLastGenerationDate());
        assertTrue(manager.isScoreRewardTaken());
        assertEquals(1, manager.saves);
    }

    @Test
    void migratedMidnightQuotaFromTheFollowingDateIsNotRerolled() {
        var manager = stored(20261010, 4);
        manager.now = time("2026-10-10T00:00:00+08:00");
        assertEquals(4, manager.ensureDailyTasksForToday());
        manager.now = time("2026-10-10T04:00:00+08:00");
        assertEquals(4, manager.ensureDailyTasksForToday());
        assertEquals(20261010, manager.getLastGenerationDate());
        assertEquals(0, manager.saves);
    }

    @Test
    void clockRollbackCannotCreateASecondQuota() {
        var manager = stored(20261011, 4);
        manager.now = time("2026-10-10T12:00:00+08:00");
        assertEquals(4, manager.ensureDailyTasksForToday());
        assertEquals(20261011, manager.getLastGenerationDate());
        assertTrue(manager.isScoreRewardTaken());
    }

    @Test
    void partialCurrentSetIsNotSilentlyRepairedOrRerolled() {
        var manager = stored(20261009, 2);
        manager.now = time("2026-10-10T03:59:59+08:00");
        assertEquals(2, manager.ensureDailyTasksForToday());
        assertEquals(0, manager.saves);
    }

    @Test
    void playerFrameTimeIsUsedInsteadOfAnotherClockRead() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        var manager = stored(0, 4);
        manager.now = time("2026-10-12T12:00:00+08:00");
        assertEquals(4, manager.resetDailyTasksForNewDay(time("2026-10-10T04:00:00+08:00")));
        assertEquals(20261010, manager.getLastGenerationDate());
    }
}
