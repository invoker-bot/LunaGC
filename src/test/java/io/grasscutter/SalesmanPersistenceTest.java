package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import dev.morphia.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.data.excels.activity.*;
import emu.grasscutter.database.*;
import emu.grasscutter.game.activity.*;
import emu.grasscutter.game.activity.salesman.*;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.GuardedItemTestStore;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import java.lang.reflect.*;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.bson.Document;
import org.junit.jupiter.api.*;

/** Exercises the real inventory and persistence entry points with an isolated datastore double. */
class SalesmanPersistenceTest {
    private emu.grasscutter.game.player.GuardedPlayerTestStore playerStore;
    private Field datastoreField;
    private Object original;
    @BeforeEach void prepare() throws Exception {
        // Match server bootstrap order: Configuration's constants depend on Grasscutter.config.
        Class.forName("emu.grasscutter.Grasscutter");
        datastoreField = DatabaseManager.class.getDeclaredField("gameDatastore"); datastoreField.setAccessible(true);
        original = datastoreField.get(null);
    }
    private void store(InvocationHandler handler) throws Exception {
        datastoreField.set(null, Proxy.newProxyInstance(Datastore.class.getClassLoader(), new Class<?>[]{Datastore.class}, handler));
    }
    private static void drain() throws Exception {
        assertTrue(DatabaseHelper.awaitIdle(java.time.Duration.ofSeconds(5)), "Pending database test jobs");
    }
    @AfterEach void restore() throws Exception { try { drain(); } finally { datastoreField.set(null, original); if(playerStore!=null)playerStore.close(); } }
    @Test void reservationSaveUsesJournalAcknowledgementAndPropagatesErrorsToTheCaller() throws Exception {
        var thread = Thread.currentThread(); var called = new AtomicBoolean();
        playerStore = new emu.grasscutter.game.player.GuardedPlayerTestStore(new TestPlayer(), () -> {});
        store((proxy, method, args) -> method.invoke(playerStore.datastore(), args));
        var data = PlayerActivityData.of().uid(12345).activityId(5003).scheduleId(5003010).detail("{}").build();
        GuardedActivityTestStore.bind(data, playerStore.datastore(), document -> {
            assertSame(thread, Thread.currentThread()); called.set(true);
            throw new IllegalStateException("Unavailable DB");
        }, ignored -> {});
        assertThrows(IllegalStateException.class, data::saveSync);
        assertThrows(IllegalStateException.class, data::save); assertTrue(called.get());
    }
    private GameItem stack(int count) throws Exception {
        var player = new TestPlayer();
        playerStore = new emu.grasscutter.game.player.GuardedPlayerTestStore(player, () -> {});
        datastoreField.set(null, playerStore.datastore());
        var item = new GameItem();
        item.setItemId(100017);
        item.setOwner(player);
        item.setCount(count);
        return item;
    }

    private Document stored(GameItem item) {
        var collection = playerStore.datastore().getDatabase().getCollection("items");
        assertEquals(1L, collection.countDocuments(new Document("ownerId", item.getOwnerId())));
        return collection.find(new Document("_id", item.getObjectId())).first();
    }

    @Test void inFlightAsyncWriteFinishesBeforeAnAcknowledgedNewerWrite() throws Exception {
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1); var started = new CountDownLatch(1);
        var item = stack(1);
        var writes = new CopyOnWriteArrayList<Integer>();
        GuardedItemTestStore.bind(item, playerStore.datastore(), false, row -> {
            if (row.getInteger("count") != 1) return;
            entered.countDown();
            try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError(e);
            }
        }, row -> writes.add(row.getInteger("count")));
        var executor = Executors.newSingleThreadExecutor();
        try {
            DatabaseHelper.saveGameAsync(item); assertTrue(entered.await(5, TimeUnit.SECONDS)); item.setCount(2);
            var newer = executor.submit(() -> { started.countDown(); DatabaseHelper.saveGameSync(item); });
            assertTrue(started.await(5, TimeUnit.SECONDS)); assertFalse(newer.isDone());
            release.countDown();
            newer.get(5, TimeUnit.SECONDS);
            drain();
            assertEquals(List.of(1, 2), writes);
            assertEquals(2, stored(item).getInteger("count"));
        } finally { release.countDown(); executor.shutdownNow(); }
    }
    @Test void queuedSavesOfARemovedStackConfirmTheSameTombstone() throws Exception {
        var item = stack(10);
        var writes = new AtomicInteger();
        GuardedItemTestStore.bind(item, playerStore.datastore(), false, row -> {},
                row -> writes.incrementAndGet());
        synchronized (item) { DatabaseHelper.saveGameAsync(item); item.setCount(0); }
        drain();
        var deleted = stored(item);
        assertTrue(deleted.getBoolean("deleted"));
        assertEquals(0, deleted.getInteger("count"));
        DatabaseHelper.saveGameSync(item);
        assertEquals(1, writes.get());
        assertEquals(deleted, stored(item));
        item.setCount(1);
        assertThrows(IllegalStateException.class, () -> DatabaseHelper.saveGameSync(item));
        assertEquals(deleted, stored(item));
    }
    private static final class TestPlayer extends Player {
        @Override public int getUid() { return 12345; }
        @Override public void sendPacket(BasePacket packet) {}
        @Override public boolean setProperty(PlayerProperty property, int value) {
            getProperties().put(property.getId(), value); return true;
        }
    }
    @Test void sevenDayExchangeGrantsActualInventoryAndPersistsAllSevenBoxSelections() throws Exception {
        var gson = new Gson(); var root = Path.of("resources/ExcelBinOutput"); var loaded = new HashSet<Integer>();
        var savedDetail = new AtomicReference<String>(); var savedPrimogems = new AtomicInteger();
        store((proxy, method, args) -> method.invoke(playerStore.datastore(), args));
        try {
            for (var row : gson.fromJson(Files.readString(root.resolve("ActivitySalesmanExcelConfigData.json")), SalesmanData[].class))
                GameData.getSalesmanDataMap().put(row.getId(), row);
            for (var row : gson.fromJson(Files.readString(root.resolve("ActivitySalesmanDailyExcelConfigData.json")), SalesmanDailyData[].class)) {
                row.onLoad(); GameData.getSalesmanDailyDataMap().put(row.getId(), row);
            }
            for (var row : gson.fromJson(Files.readString(root.resolve("RewardExcelConfigData.json")), RewardData[].class))
                if (row.getId() >= 470001 && row.getId() <= 470007) { row.onLoad(); GameData.getRewardDataMap().put(row.getId(), row); }
            var needed = new HashSet<Integer>();
            for (int day = 1; day <= 7; day++) for (var param : GameData.getSalesmanDailyDataMap().get(day).getCostItemList()) needed.add(param.getId());
            var totals = new HashMap<Integer, Integer>();
            for (int id = 470001; id <= 470007; id++) for (var param : GameData.getRewardDataMap().get(id).getRewardItemList()) {
                needed.add(param.getId()); totals.merge(param.getId(), param.getCount(), Integer::sum);
            }
            for (var row : gson.fromJson(Files.readString(root.resolve("MaterialExcelConfigData.json")), ItemData[].class))
                if (needed.contains(row.getId())) { loaded.add(row.getId()); GameData.getItemDataMap().put(row.getId(), row); }
            var player = new TestPlayer(); long now = Instant.parse("2026-10-01T12:00:00Z").toEpochMilli();
            playerStore = new emu.grasscutter.game.player.GuardedPlayerTestStore(player, () -> {},
                    document -> savedPrimogems.set(player.getPrimogems()));
            var config = new ActivityConfigItem(); config.setActivityId(5003); config.setActivityType(3); config.setScheduleId(5003010);
            config.setBeginTime(new Date(now - 1000)); config.setEndTime(new Date(now + 8 * 86400000L)); config.onLoad();
            var data = PlayerActivityData.of().activityId(5003).scheduleId(5003010).detail("{}").build();
            GuardedActivityTestStore.bind(data, playerStore.datastore(), ignored -> {},
                    document -> savedDetail.set(document.getString("detail")));
            for (int day = 1; day <= 7; day++) {
                long current = now + (day - 1) * 86400000L;
                for (var cost : SalesmanSchedule.daily(config, current).getCostItemList()) assertTrue(player.getInventory().addItem(cost));
                assertEquals(0, SalesmanTalk.complete(data, config, 4100100 + day, 12, current, data::saveSync));
                assertEquals(0, SalesmanDelivery.deliver(data, config, 12, current, costs -> SalesmanRewardDelivery.pay(player, costs), data::saveSync));
                synchronized (player.getInventory()) {
                    var result = SalesmanRewards.take(data, config, 12, current, 8 - day, () -> 0.99, bound -> 0,
                            reward -> SalesmanRewardDelivery.validate(player, reward), reward -> SalesmanRewardDelivery.grant(player, reward), data::saveSync);
                    assertEquals(0, result.retcode());
                }
            }
            drain(); assertEquals(210, player.getPrimogems()); assertEquals(210, savedPrimogems.get());
            assertEquals(totals.get(202).intValue(), player.getMora());
            for (var total : totals.entrySet()) if (total.getKey() != 201 && total.getKey() != 202)
                assertEquals(total.getValue().intValue(), player.getInventory().getItemCountById(total.getKey()));
            var reloaded = playerStore.datastore().find(PlayerActivityData.class).first();
            assertEquals(savedDetail.get(), reloaded.getDetail());
            assertEquals(7, SalesmanSchedule.progress(reloaded).selectedRewardIdMap().size());
            assertEquals(0, SalesmanSchedule.progress(reloaded).remainingChances());
        } finally {
            drain(); for (int id : loaded) GameData.getItemDataMap().remove(id);
            GameData.getSalesmanDataMap().clear(); GameData.getSalesmanDailyDataMap().clear();
            for (int id = 470001; id <= 470007; id++) GameData.getRewardDataMap().remove(id);
        }
    }
}
