package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.home.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureCurModuleArrangeCountNotifyOuterClass.FurnitureCurModuleArrangeCountNotify;
import emu.grasscutter.net.proto.HomeBasicInfoNotifyOuterClass.HomeBasicInfoNotify;
import emu.grasscutter.net.proto.HomeMarkPointNotifyOuterClass.HomeMarkPointNotify;
import emu.grasscutter.net.proto.PlayerHomeCompInfoNotifyOuterClass.PlayerHomeCompInfoNotify;
import emu.grasscutter.server.packet.recv.*;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.junit.jupiter.api.*;

class HomeSnapshot72Test extends QuestTestFixture {
    private GameHome home;

    @BeforeEach
    void setupHome() throws Exception {
        home = GameHome.create(player.getUid());
        home.setPlayer(player);
        replaceField(Player.class, player, "home", home);
        player.setNickname("Test Owner");
        player.setCurrentRealmId(1);
        player.setRealmList(Set.of(1, 2));
        player.setSeenRealmList(Set.of(2));
        player.setHomeRewardedLevels(Set.of(5));
        player.getSession().setPlayer(player);
    }

    private HomeFurnitureItem furniture(int id) {
        return HomeFurnitureItem.of().furnitureId(id).build();
    }

    private HomeSceneItem layout(int id, int furniture) {
        var open = HomeBlockItem.of().blockId(1).unlocked(true)
                .deployFurnitureList(List.of(furniture(furniture), furniture(370001)))
                .persistentFurnitureList(List.of(furniture(370003))).build();
        var locked = HomeBlockItem.of().blockId(2).unlocked(false)
                .deployFurnitureList(List.of(furniture(370005))).build();
        return HomeSceneItem.of().sceneId(id).blockItems(Map.of(1, open, 2, locked)).build();
    }

    private Map<Integer, Integer> counts() throws Exception {
        player.packets.clear();
        new HandlerGetFurnitureCurModuleArrangeCountReq().handle(player.getSession(), new byte[0], new byte[0]);
        assertEquals(1, player.packets.size());
        var response = player.packets.get(0);
        assertEquals(PacketOpcodes.FurnitureCurModuleArrangeCountNotify, response.getOpcode());
        var msg = FurnitureCurModuleArrangeCountNotify.parseFrom(response.getData());
        var found = new LinkedHashMap<Integer, Integer>();
        for (var entry : msg.getFurnitureArrangeCountListList())
            assertNull(found.put(entry.getKey(), entry.getValue()));
        return found;
    }

    @Test
    void activeLayoutCountsPlacedItemsAcrossRoomsAndExcludesOtherRealms() throws Exception {
        home.getSceneMap().put(2001, layout(2001, 370001));
        home.getMainHouseMap().put(2001, layout(2202, 370002));
        home.getSceneMap().put(2002, layout(2002, 370009));
        var animals = List.of(HomeAnimalItem.of().furnitureId(380001).build());
        home.getSceneMap().get(2001).getBlockItems().get(1).setDeployAnimalList(animals);
        var expected = Map.of(370001, 3, 370002, 1, 380001, 1);
        assertEquals(expected, counts());
        assertEquals(List.of(370001, 370002, 380001), new ArrayList<>(counts().keySet()));
        player.setCurrentRealmId(2);
        assertEquals(Map.of(370009, 1, 370001, 1), counts());
        assertEquals(Set.of(2001), home.getMainHouseMap().keySet());
    }

    @Test
    void missingAndForeignHomesNeverCreateLayoutsOrExposeStock() throws Exception {
        assertEquals(Map.of(), counts());
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
        home.getSceneMap().put(2001, layout(2001, 370008));
        home.setOwnerUid(90001);
        assertEquals(Map.of(), counts());
        home.setOwnerUid(player.getUid());
        player.setRealmList(null);
        assertEquals(Map.of(), counts());
        player.setRealmList(Set.of(2));
        assertEquals(Map.of(), counts());
    }

    @Test
    void aMissingOrForeignLayoutCannotSendAnEmptyBasicInfoMessage() throws Exception {
        var handler = new HandlerHomeGetBasicInfoReq();
        player.packets.clear();
        player.setRealmList(null);
        handler.handle(player.getSession(), new byte[0], new byte[0]);
        assertTrue(player.packets.isEmpty(), "A locked home has no basic_info to publish");
        player.setRealmList(Set.of(1));
        home.setOwnerUid(player.getUid() + 1);
        handler.handle(player.getSession(), new byte[0], new byte[0]);
        assertTrue(player.packets.isEmpty());
        home.setOwnerUid(player.getUid());
        handler.handle(player.getSession(), new byte[0], new byte[0]);
        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(PacketOpcodes.HomeBasicInfoNotify, packet.getOpcode());
        assertTrue(HomeBasicInfoNotify.parseFrom(packet.getData()).hasBasicInfo());
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
    }

    @Test
    void basicInfoCanBeReadOutsideTheHomeWithoutGeneratingRooms() throws Exception {
        assertNull(player.getCurHomeWorld());
        var packet = new PacketHomeBasicInfoNotify(player, false);
        var info = HomeBasicInfoNotify.parseFrom(packet.getData()).getBasicInfo();
        assertEquals(1, info.getCurModuleId());
        assertEquals(player.getUid(), info.getHomeOwnerUid());
        assertEquals("Test Owner", info.getOwnerNickName());
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
        new PacketHomeComfortInfoNotify(player);
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
    }

    @Test
    void legacyListsMayBeAbsentWithoutLosingOwnedModules() throws Exception {
        player.setSeenRealmList(null);
        player.setHomeRewardedLevels(null);
        var packet = new PacketPlayerHomeCompInfoNotify(player);
        var data = PlayerHomeCompInfoNotify.parseFrom(packet.getData()).getCompInfo();
        assertEquals(Set.of(1, 2), new HashSet<>(data.getUnlockedModuleIdListList()));
        assertTrue(data.getSeenModuleIdListList().isEmpty());
        assertTrue(data.getLevelupRewardGotLevelListList().isEmpty());
    }

    @Test
    void marksUseOnlySavedScenesAndDoNotFillMissingBlockLists() throws Exception {
        var outdoor = layout(2001, 370007);
        outdoor.setBornPos(new emu.grasscutter.game.world.Position(1f, 2f, 3f));
        outdoor.setDjinnPos(new emu.grasscutter.game.world.Position(4f, 5f, 6f));
        home.getSceneMap().put(2001, outdoor);
        home.getMainHouseMap().put(2001, layout(2202, 370008));
        var data = HomeMarkPointNotify.parseFrom(new PacketHomeMarkPointNotify(player).getData());
        assertEquals(2, data.getMarkPointDataListCount());
        var first = data.getMarkPointDataList(0);
        assertEquals(2001, first.getSceneId());
        assertEquals(1, first.getModuleId());
        assertEquals(2202, data.getMarkPointDataList(1).getSceneId());
        assertNull(outdoor.getBlockItems().get(1).getDeployNPCList());
        if (BuildConfig.VERSION.equals("7.2.0")) {
            assertFalse(first.hasSafePointPos());
            assertFalse(first.hasTeapotSpiritPos());
            assertEquals(Set.of(11, 15), UnknownFieldSet.parseFrom(first.toByteArray()).asMap().keySet());
        } else {
            assertTrue(first.hasSafePointPos());
            assertTrue(first.hasTeapotSpiritPos());
        }
    }

    @Test
    void moduleInfoAndCountWireTagsStayDistinct() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(9546, PacketOpcodes.GetPlayerHomeCompInfoReq);
        assertEquals(25564, PacketOpcodes.PlayerHomeCompInfoNotify);
        assertEquals(498, PacketOpcodes.GetFurnitureCurModuleArrangeCountReq);
        assertEquals(27587, PacketOpcodes.FurnitureCurModuleArrangeCountNotify);
        assertEquals(10, FurnitureCurModuleArrangeCountNotify.FURNITURE_ARRANGE_COUNT_LIST_FIELD_NUMBER);
        var wire = UnknownFieldSet.parseFrom(new PacketPlayerHomeCompInfoNotify(player).getData());
        var info = UnknownFieldSet.parseFrom(wire.getField(11).getLengthDelimitedList().get(0));
        assertArrayEquals(new byte[] {1, 2}, info.getField(2).getLengthDelimitedList().get(0).toByteArray());
        assertArrayEquals(new byte[] {2}, info.getField(13).getLengthDelimitedList().get(0).toByteArray());
        assertArrayEquals(new byte[] {5}, info.getField(15).getLengthDelimitedList().get(0).toByteArray());
    }
}
