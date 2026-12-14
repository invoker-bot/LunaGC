package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.home.*;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;

class LegacyHomeLoadTest extends QuestTestFixture {
    private static final int HOUSE = 370088;
    private GameHome home;
    private ItemData previous;

    @BeforeEach
    void fixtures() {
        store.getMapper().map(GameHome.class);
        previous = GameData.getItemDataMap().put(HOUSE, gson.fromJson(
                "{id:370088,roomSceneId:2202}", ItemData.class));
        home = GameHome.create(player.getUid());
    }

    @AfterEach
    void restoreItem() {
        if (home == null) return;
        if (previous == null) GameData.getItemDataMap().remove(HOUSE);
        else GameData.getItemDataMap().put(HOUSE, previous);
    }

    private HomeSceneItem outdoor(int id) {
        return HomeSceneItem.of().sceneId(id).blockItems(Map.of())
                .mainHouse(HomeFurnitureItem.of().furnitureId(HOUSE).build()).build();
    }

    private HomeSceneItem room(int version) {
        var block = HomeBlockItem.of().blockId(1).unlocked(true)
                .deployFurnitureList(List.of(HomeFurnitureItem.of().furnitureId(370005).build())).build();
        return HomeSceneItem.of().sceneId(2202).tmpVersion(version).blockItems(Map.of(1, block)).build();
    }

    private GameHome load() {
        DatabaseHelper.saveGameSync(home);
        return GameHome.getByUid(player.getUid());
    }

    @Test
    void loadsHomeWithoutLegacyMapsOrAnyOnlineOwner() {
        home.setSceneMap(null);
        home.setMainHouseMap(null);
        home.setStoredCoin(28);
        var restored = load();
        assertTrue(restored.getSceneMap().isEmpty());
        assertTrue(restored.getMainHouseMap().isEmpty());
        assertEquals(28, restored.getStoredCoin());
    }

    @Test
    void onlyUniqueRoomAssociationsAreMigratedAndPersisted() throws Exception {
        home.getSceneMap().put(2001, outdoor(2001));
        home.getSceneMap().put(2202, room(17));
        var restored = load();
        assertEquals(Set.of(2001), restored.getSceneMap().keySet());
        assertEquals(17, restored.getMainHouseMap().get(2001).getTmpVersion());
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        var again = GameHome.getByUid(player.getUid());
        var room = again.getMainHouseMap().get(2001);
        assertEquals(17, room.getTmpVersion());
        assertEquals(370005, room.getBlockItems().get(1).getDeployFurnitureList().get(0).getFurnitureId());
        assertNotNull(room.getBlockItems().get(1).getDeployNPCList());
    }

    @Test
    void anAmbiguousRoomIsPreservedWithoutGuessingTheOwnerModule() {
        home.getSceneMap().put(2001, outdoor(2001));
        home.getSceneMap().put(2002, outdoor(2002));
        home.getSceneMap().put(2202, room(18));
        var restored = load();
        assertEquals(18, restored.getSceneMap().get(2202).getTmpVersion());
        assertTrue(restored.getMainHouseMap().isEmpty());
    }

    @Test
    void aCurrentRoomIsNeverOverwrittenByTheOldOne() {
        home.getSceneMap().put(2001, outdoor(2001));
        home.getSceneMap().put(2202, room(3));
        home.getMainHouseMap().put(2001, room(20));
        var restored = load();
        assertEquals(20, restored.getMainHouseMap().get(2001).getTmpVersion());
        assertEquals(3, restored.getSceneMap().get(2202).getTmpVersion());
    }

    @Test
    void missingIndoorListsAndOfflineGuestsCanLoadBeforeTheOwnerLogsIn() {
        var room = room(4);
        room.getBlockItems().get(1).setDeployNPCList(
                List.of(HomeNPCItem.of().avatarId(10000007).costumeId(41).build()));
        home.getMainHouseMap().put(2001, room);
        var restored = load();
        var block = restored.getMainHouseMap().get(2001).getBlockItems().get(1);
        assertEquals(41, block.getDeployNPCList().get(0).getCostumeId());
        assertNotNull(block.getDeployAnimalList());
        assertNotNull(block.getPersistentFurnitureList());
    }
}
