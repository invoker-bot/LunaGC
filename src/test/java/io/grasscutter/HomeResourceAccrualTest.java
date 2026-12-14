package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.HomeWorldLevelData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.home.*;
import emu.grasscutter.game.player.Player;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

class HomeResourceAccrualTest extends QuestTestFixture {
    private GameHome home;
    private HomeWorldLevelData oldLevel;
    private ItemData oldFurniture;
    private static final int FURNITURE = 370001;

    @BeforeEach
    void createHome() throws Exception {
        store.getMapper().map(GameHome.class);
        home = GameHome.create(player.getUid());
        home.setPlayer(player);
        replaceField(Player.class, player, "home", home);
        player.setRealmList(Set.of(1));
        player.setCurrentRealmId(1);
        player.setNickname("Owner");
        player.getSession().setPlayer(player);
        home.getSceneMap().put(2001, scene(2001, 0));
        oldLevel = GameData.getHomeWorldLevelDataMap().put(1, gson.fromJson(
                "{level:1,homeCoinStoreLimit:300,homeFetterExpStoreLimit:50}", HomeWorldLevelData.class));
        oldFurniture = GameData.getItemDataMap().put(FURNITURE, gson.fromJson(
                "{id:370001,comfort:1000}", ItemData.class));
    }

    @AfterEach
    void restoreHome() {
        if (home == null) return;
        if (oldLevel == null) GameData.getHomeWorldLevelDataMap().remove(1);
        else GameData.getHomeWorldLevelDataMap().put(1, oldLevel);
        if (oldFurniture == null) GameData.getItemDataMap().remove(FURNITURE);
        else GameData.getItemDataMap().put(FURNITURE, oldFurniture);
    }

    private static HomeSceneItem scene(int id, int copies) {
        var item = HomeFurnitureItem.of().furnitureId(FURNITURE).build();
        var block = HomeBlockItem.of().blockId(1).unlocked(true)
                .deployFurnitureList(Collections.nCopies(copies, item)).build();
        return HomeSceneItem.of().sceneId(id).blockItems(Map.of(1, block)).build();
    }

    private int now() {
        return Math.toIntExact(Instant.now().getEpochSecond());
    }

    @Test
    void firstLoginStartsAClockInsteadOfFillingTheStoreSince1970() throws Exception {
        int start = now();
        home.onOwnerLogin(player);
        assertEquals(0, home.getStoredCoin());
        assertEquals(0, home.getStoredFetterExp());
        assertTrue(home.getLastUpdatedTime() >= start);
        assertTrue(home.getNextUpdateTime() > start);
        assertTrue(home.getNextUpdateTime() <= now() + 3600);
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        var persisted = DatabaseHelper.getHomeByUid(player.getUid());
        assertNotNull(persisted);
        assertEquals(home.getNextUpdateTime(), persisted.getNextUpdateTime());
    }

    @Test
    void delayedTickAndLoginApplyTheSameMissedIntervalsExactlyOnce() {
        int start = now();
        home.setLastUpdatedTime(start - 3 * 3600 - 1);
        home.setNextUpdateTime(start - 2 * 3600 - 1);
        home.updateHourlyResources(player);
        assertEquals(12, home.getStoredCoin());
        assertEquals(6, home.getStoredFetterExp());
        int next = home.getNextUpdateTime();
        home.onOwnerLogin(player);
        home.updateHourlyResources(player);
        assertEquals(next, home.getNextUpdateTime());
        assertEquals(12, home.getStoredCoin());
        assertEquals(6, home.getStoredFetterExp());
    }

    @Test
    void fullStorageStillPersistsTheNextBoundaryToPreventDoubleRecovery() throws Exception {
        home.setStoredCoin(300);
        home.setStoredFetterExp(50);
        home.setLastUpdatedTime(now() - 7200);
        home.setNextUpdateTime(now() - 3600);
        home.onOwnerLogin(player);
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        var persisted = DatabaseHelper.getHomeByUid(player.getUid());
        assertNotNull(persisted);
        assertEquals(home.getNextUpdateTime(), persisted.getNextUpdateTime());
        assertEquals(300, persisted.getStoredCoin());
        assertEquals(50, persisted.getStoredFetterExp());
    }

    @Test
    void oldSaveWithOnlyALastUpdateCatchesUpWithoutCreditingBeforeThatTime() {
        home.setLastUpdatedTime(now() - 7200);
        home.updateHourlyResources(player);
        assertEquals(8, home.getStoredCoin());
        assertEquals(4, home.getStoredFetterExp());
        home.updateHourlyResources(player);
        assertEquals(8, home.getStoredCoin());
    }

    @Test
    void bothTypesClampIndependentlyAndForeignPlayersCannotMoveTheClock() {
        home.setNextUpdateTime(now() - 4 * 3600 + 30);
        home.setStoredCoin(295);
        home.setStoredFetterExp(20);
        var boundary = home.getNextUpdateTime();
        home.setOwnerUid(99999);
        home.updateHourlyResources(player);
        assertEquals(boundary, home.getNextUpdateTime());
        assertEquals(295, home.getStoredCoin());
        home.setOwnerUid(player.getUid());
        home.updateHourlyResources(player);
        assertEquals(300, home.getStoredCoin());
        assertEquals(28, home.getStoredFetterExp());
    }

    @Test
    void countIndoorAndOutdoorTogetherButNeverPoolSeparateRealms() {
        player.setRealmList(Set.of(1, 2));
        home.getSceneMap().put(2001, scene(2001, 1));
        home.getMainHouseMap().put(2001, scene(2201, 1));
        home.getSceneMap().put(2002, scene(2002, 1));
        assertEquals(List.of(8, 2), home.getComfortResources(player));
        assertEquals(Set.of(2001), home.getMainHouseMap().keySet());
        player.setRealmList(Set.of());
        assertEquals(List.of(0, 0), home.getComfortResources(player));
    }

    @Test
    void noOwnedModuleMeansNoResourceAndNoInventedScene() {
        player.setRealmList(null);
        home.getSceneMap().clear();
        home.setNextUpdateTime(now() - 6 * 3600);
        home.updateHourlyResources(player);
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
        assertEquals(0, home.getStoredCoin());
        assertEquals(0, home.getStoredFetterExp());
    }
}
