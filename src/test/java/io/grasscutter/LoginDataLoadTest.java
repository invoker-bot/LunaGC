package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import dev.morphia.Datastore;
import emu.grasscutter.data.ResourceLoader;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.achievement.Achievements;
import emu.grasscutter.game.player.BasePlayerManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.server.game.GameSession;
import java.lang.reflect.Proxy;
import java.util.concurrent.*;
import org.bson.Document;
import org.junit.jupiter.api.*;

class LoginDataLoadTest extends QuestTestFixture {
    private static final class Probe extends Player {
        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch release = new CountDownLatch(1);
        final IllegalStateException failure = new IllegalStateException("Injected schedule failure");
        boolean fail;
        boolean finished;
        boolean removed;
        int writes;

        @Override public void save() { writes++; }
        @Override public void removeFromServer() { removed = true; }

        @Override public void loadBattlePassManager() {
            entered.countDown();
            if (fail) throw failure;
            try {
                if (!release.await(5, TimeUnit.SECONDS)) throw new AssertionError("No test release");
                finished = true;
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
        }
    }

    private Probe playerWithCachedInventory() throws Exception {
        replaceField(ResourceLoader.class, null, "loadedAll", true);
        var probe = new Probe();
        probe.setUid(10009);
        new GameSession(player.server).setPlayer(probe);
        replaceField(BasePlayerManager.class, probe.getAvatars(), "loaded", true);
        replaceField(BasePlayerManager.class, probe.getInventory(), "loaded", true);
        return probe;
    }

    @Test
    void loadedInventoryDoesNotPermitReturningBeforeOtherManagers() throws Exception {
        var target = playerWithCachedInventory();
        var caller = Executors.newSingleThreadExecutor();
        try {
            var login = caller.submit(target::loadFromDatabase);
            assertTrue(target.entered.await(5, TimeUnit.SECONDS));
            try {
                assertThrows(TimeoutException.class, () -> login.get(100, TimeUnit.MILLISECONDS),
                        "login became available while the schedule was still loading");
            } finally {
                target.release.countDown();
            }
            login.get(5, TimeUnit.SECONDS);
            assertTrue(target.finished);
            assertNotNull(target.getDailyTaskManager());
            assertNotNull(target.getAchievements());
            assertTrue(target.getFriendsList().hasLoaded());
        } finally {
            target.release.countDown();
            caller.shutdownNow();
            assertTrue(caller.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void loaderFailureReachesLoginAndDisconnectDoesNotPersistAPartialPlayer() throws Exception {
        var target = playerWithCachedInventory();
        target.fail = true;
        var error = assertThrows(IllegalStateException.class, target::loadFromDatabase);
        assertSame(target.failure, error);
        int writes = target.writes;
        target.onLogout();
        assertTrue(target.removed);
        assertEquals(writes, target.writes);
    }

    @Test
    void aDecodeErrorDoesNotDeleteOrReplaceAchievements() throws Exception {
        var database = store.getDatabase();
        assertTrue(database.getName().startsWith("lunagc_quest_progress_"));
        var collection = database.getCollection("achievements");
        var record = new Document("uid", 10009).append("takenGoalRewardIdList", java.util.List.of(77));
        collection.insertOne(record);
        var broken = (Datastore) Proxy.newProxyInstance(Datastore.class.getClassLoader(),
                new Class<?>[] {Datastore.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getDatabase")) return database;
                    if (method.getName().equals("find") && args[0] == Achievements.class)
                        throw new IllegalArgumentException("unreadable achievement row");
                    return method.invoke(store, args);
                });
        replaceField(DatabaseManager.class, null, "gameDatastore", broken);
        boolean failed = false;
        try {
            DatabaseHelper.getAchievementData(10009);
        } catch (IllegalArgumentException expected) {
            failed = true;
        }
        assertEquals(record, collection.find(new Document("uid", 10009)).first());
        assertTrue(failed, "unreadable is distinct from a genuinely new player");
    }
}
