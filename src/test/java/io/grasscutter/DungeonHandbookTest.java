package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.binout.ScenePointEntry;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.*;
import emu.grasscutter.net.proto.DailyDungeonEntryInfoOuterClass.DailyDungeonEntryInfo;
import emu.grasscutter.net.proto.DungeonEntryInfoReqOuterClass.DungeonEntryInfoReq;
import emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp;
import emu.grasscutter.net.proto.Uint32PairOuterClass.Uint32Pair;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoReqOuterClass.GetDailyDungeonEntryInfoReq;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.game.dungeons.DungeonHandbook;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerGetDailyDungeonEntryInfoReq;
import emu.grasscutter.server.packet.recv.HandlerDungeonEntryInfoReq;
import emu.grasscutter.server.packet.send.PacketDungeonEntryInfoRsp;
import emu.grasscutter.server.packet.send.PacketGetDailyDungeonEntryInfoRsp;
import java.time.Instant;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;

class DungeonHandbookTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private static final byte[] SCENE_THREE = {(byte) (V72 ? 48 : 40), 3};
    private final Gson gson = new Gson();
    private Map<Integer, DungeonEntryData> entries;
    private Map<Integer, DungeonData> dungeons;
    private Map<Integer, ScenePointEntry> points;
    private Map<Integer, DailyDungeonData> rotations;

    @BeforeEach
    void setup() {
        entries = new HashMap<>(GameData.getDungeonEntryDataMap());
        dungeons = new HashMap<>(GameData.getDungeonDataMap());
        points = new HashMap<>(GameData.getScenePointEntryMap());
        rotations = new HashMap<>(GameData.getDailyDungeonDataMap());
        GameData.getDungeonEntryDataMap().clear();
        GameData.getDungeonDataMap().clear();
        GameData.getScenePointEntryMap().clear();
        GameData.getDailyDungeonDataMap().clear();
        var entry = gson.fromJson("{id:1,sceneId:3,dungeonEntryId:48,isShowInAdvHandbook:true,isDefaultOpen:true}", DungeonEntryData.class);
        GameData.getDungeonEntryDataMap().put(1, entry);
        var point = gson.fromJson("{id:48,dungeonIds:[1100]}", PointData.class);
        GameData.getScenePointEntryMap().put((3 << 16) + 48, new ScenePointEntry(3, point));
        GameData.getDungeonDataMap().put(1100, gson.fromJson("{id:1100,limitLevel:1}", DungeonData.class));
    }

    @AfterEach
    void restore() {
        GameData.getDungeonEntryDataMap().clear();
        GameData.getDungeonEntryDataMap().putAll(entries);
        GameData.getDungeonDataMap().clear();
        GameData.getDungeonDataMap().putAll(dungeons);
        GameData.getScenePointEntryMap().clear();
        GameData.getScenePointEntryMap().putAll(points);
        GameData.getDailyDungeonDataMap().clear();
        GameData.getDailyDungeonDataMap().putAll(rotations);
    }

    @Test
    void nativeHandbookRequestUsesProfileSceneTag() throws Exception {
        assertEquals(V72 ? 6912 : 20841, PacketOpcodes.GetDailyDungeonEntryInfoReq);
        assertEquals(3, GetDailyDungeonEntryInfoReq.parseFrom(SCENE_THREE).getSceneId());
        assertArrayEquals(SCENE_THREE, GetDailyDungeonEntryInfoReq.newBuilder().setSceneId(3).build().toByteArray());
    }

    @Test
    void handbookPublishesThePortalsRealDungeonInsteadOf130() throws Exception {
        var reply = GetDailyDungeonEntryInfoRsp.parseFrom(new PacketGetDailyDungeonEntryInfoRsp(3).getData());
        assertEquals(1, reply.getDailyDungeonInfoListCount());
        var entry = reply.getDailyDungeonInfoList(0);
        assertEquals(1100, entry.getRecommendDungeonId());
        assertEquals(1100, entry.getRecommendDungeonEntryInfo().getDungeonId());
        assertEquals(List.of(1100), entry.getHaoiogcmaimList());
    }

    @Test
    void hiddenAndUnresolvableEntriesAreNotPublished() throws Exception {
        for (int id : new int[] {2, 3})
            GameData.getDungeonEntryDataMap().put(id, gson.fromJson(
                    "{id:" + id + ",sceneId:3,dungeonEntryId:" + (id == 2 ? 48 : 99)
                            + ",isShowInAdvHandbook:" + (id != 2) + "}", DungeonEntryData.class));
        var reply = GetDailyDungeonEntryInfoRsp.parseFrom(new PacketGetDailyDungeonEntryInfoRsp(3).getData());
        assertEquals(List.of(1), reply.getDailyDungeonInfoListList().stream()
                .map(DailyDungeonEntryInfo::getDungeonEntryConfigId).toList());
    }

    @Test
    void nativeHandbookTagsDoNotConfuseDungeonIdsWithFlags() throws Exception {
        if (V72) {
            var payload = UnknownFieldSet.parseFrom(new PacketGetDailyDungeonEntryInfoRsp(3).getData());
            var info = UnknownFieldSet.parseFrom(payload.getField(7).getLengthDelimitedList().get(0));
            assertEquals(Set.of(1, 3, 5, 14, 15), info.asMap().keySet());
            assertEquals(List.of(48L), info.getField(15).getVarintList());
            assertEquals(List.of(1L), info.getField(14).getVarintList());
            assertEquals(List.of(1100L), info.getField(5).getVarintList());
            assertEquals(List.of(1100L), UnknownFieldSet.parseFrom(info.getField(3)
                    .getLengthDelimitedList().get(0)).getField(1).getVarintList());
            return;
        }
        var entry = DailyDungeonEntryInfo.parseFrom(new byte[] {8, 1, 24, 1});
        assertTrue(entry.getEDEOIILGGJC());
        assertTrue(entry.getAKNPDDFHEKO());
        assertFalse(DailyDungeonEntryInfo.getDescriptor().getFields().stream()
                .anyMatch(field -> field.getNumber() >= 50000));
    }

    private void dungeon(int id, int rank) {
        GameData.getDungeonDataMap().put(id, gson.fromJson("{id:" + id + ",limitLevel:" + rank + "}", DungeonData.class));
    }

    private PointData point(String json) {
        var point = gson.fromJson(json, PointData.class);
        GameData.getScenePointEntryMap().put((3 << 16) + point.getId(), new ScenePointEntry(3, point));
        return point;
    }

    private void rotation(String json) {
        var row = gson.fromJson(json, DailyDungeonData.class);
        row.onLoad();
        GameData.getDailyDungeonDataMap().put(row.getId(), row);
    }

    @Test
    void batchQueryDeduplicatesBySceneAndPointAndUsesTheHandbookRecommendation() throws Exception {
        try (var environment = new AbilityTestFixture()) {
            var player = new InvestigationRewardTest.ClaimPlayer();
            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 25);
            dungeon(1200, 20);
            dungeon(1300, 30);
            point("{id:48,dungeonIds:[1100,1200,1300,1200]}");
            point("{id:49,dungeonIds:[1300]}");
            var sent = new ArrayList<BasePacket>();
            var session = new GameSession(environment.scene.getWorld().getServer()) {
                @Override public emu.grasscutter.game.player.Player getPlayer() { return player; }
                @Override public void send(BasePacket packet) { sent.add(packet); }
            };
            var req = DungeonEntryInfoReq.newBuilder().setJpmdjmadpil(true);
            for (int id : List.of(48, 48, 400, 49)) {
                req.addScenePointIdList(Uint32Pair.newBuilder().setKey(3).setValue(id));
            }
            new HandlerDungeonEntryInfoReq().handle(session, new byte[0], req.build().toByteArray());
            assertEquals(1, sent.size());
            assertEquals(V72 ? 25586 : 9782, sent.get(0).getOpcode());
            var reply = DungeonEntryInfoRsp.parseFrom(sent.get(0).getData());
            assertEquals(0, reply.getRetcode());
            assertTrue(reply.getJpmdjmadpil());
            assertEquals(2, reply.getDungeonEntryPointListCount());
            assertEquals(48, reply.getPointId());
            assertEquals(3, reply.getDungeonEntryPointList(0).getSceneId());
            assertEquals(49, reply.getDungeonEntryPointList(1).getPointId());
            assertEquals(1200, reply.getRecommendDungeonId());
            assertEquals(1300, reply.getDungeonEntryPointList(1).getRecommendDungeonId());
            assertEquals(3, reply.getDungeonEntryListCount());
            assertEquals(reply.getDungeonEntryListList(), reply.getDungeonEntryPointList(0).getDungeonEntryListList());
            if (V72) {
                assertEquals(Set.of(8, 13), UnknownFieldSet.parseFrom(req.build().toByteArray()).asMap().keySet());
                assertEquals(Set.of(4, 7, 9, 12, 13), UnknownFieldSet.parseFrom(sent.get(0).getData()).asMap().keySet());
            }
            sent.clear();
            var unknown = DungeonEntryInfoReq.newBuilder().setSceneId(4).setPointId(48).build();
            new HandlerDungeonEntryInfoReq().handle(session, new byte[0], unknown.toByteArray());
            assertEquals(1, sent.size());
            assertNotEquals(0, DungeonEntryInfoRsp.parseFrom(sent.get(0).getData()).getRetcode());
        }
    }

    @Test
    void requestHandlerUsesNativeSceneAndPublishesPlayerSpecificRecommendations() throws Exception {
        try (var environment = new AbilityTestFixture()) {
            var player = new InvestigationRewardTest.ClaimPlayer();
            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 25);
            dungeon(1200, 20);
            point("{id:48,dungeonIds:[1100,1200]}");
            var sent = new ArrayList<BasePacket>();
            var session = new GameSession(environment.scene.getWorld().getServer()) {
                @Override public emu.grasscutter.game.player.Player getPlayer() { return player; }
                @Override public void send(BasePacket packet) { sent.add(packet); }
            };
            var registration = HandlerGetDailyDungeonEntryInfoReq.class.getAnnotation(Opcodes.class);
            assertEquals(V72 ? 6912 : 20841, registration.value());
            assertFalse(registration.disabled());
            new HandlerGetDailyDungeonEntryInfoReq().handle(session, new byte[0], SCENE_THREE);
            assertEquals(1, sent.size());
            assertEquals(V72 ? 27460 : 1412, sent.get(0).getOpcode());
            var reply = GetDailyDungeonEntryInfoRsp.parseFrom(sent.get(0).getData());
            assertEquals(1200, reply.getDailyDungeonInfoList(0).getRecommendDungeonId());
        }
    }

    @Test
    void highestEligibleDifficultyIsRecommendedAndItsIdIsFirst() throws Exception {
        try (var environment = new AbilityTestFixture()) {
            var player = new InvestigationRewardTest.ClaimPlayer();
            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 25);
            dungeon(1200, 20);
            dungeon(1300, 30);
            point("{id:48,dungeonIds:[1300,1100,1200,1200]}");
            var entry = DungeonHandbook.entries(player, 3, Instant.now()).get(0);
            assertEquals(1200, entry.getRecommendDungeonId());
            assertEquals(List.of(1200, 1300, 1100), entry.getHaoiogcmaimList());
            assertFalse(entry.getRecommendDungeonEntryInfo().getIsPassed());
        }
    }

    @Test
    void belowAllRequiredRanksPreviewsLowestDifficultyWithoutUnlockingIt() throws Exception {
        try (var environment = new AbilityTestFixture()) {
            var player = new InvestigationRewardTest.ClaimPlayer();
            player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 1);
            dungeon(1200, 20);
            dungeon(1300, 30);
            point("{id:48,dungeonIds:[1300,1200]}");
            player.getForceLockedScenePoints(3).add(48);
            var entry = DungeonHandbook.entries(player, 3, Instant.now()).get(0);
            assertEquals(1200, entry.getRecommendDungeonId());
            assertFalse(entry.getIsQuickOpen());
            assertFalse(entry.getEDEOIILGGJC());
            assertFalse(entry.getAKNPDDFHEKO());
            assertTrue(player.getUnlockedScenePoints(3).isEmpty());
            assertTrue(player.getUnlockedSceneAreas(3).isEmpty());
            assertTrue(player.getPlayerProgress().getCompletedDungeons().isEmpty());
            assertTrue(player.isScenePointForceLocked(3, 48));
        }
    }

    @Test
    void zeroSceneDefaultsToOverworldButAnotherSceneDoesNotLeakItsEntries() throws Exception {
        assertEquals(1, DungeonHandbook.entries(null, 0, Instant.now()).size());
        assertTrue(DungeonHandbook.entries(null, 9, Instant.now()).isEmpty());
        assertTrue(DungeonHandbook.entries(null, -1, Instant.now()).isEmpty());
    }

    @Test
    void catalogueOrderIsStableAndIndependentOfHashMapOrder() {
        for (int id : new int[] {99, 50, 3})
            GameData.getDungeonEntryDataMap().put(id, gson.fromJson("{id:" + id + ",sceneId:3,dungeonEntryId:48,isShowInAdvHandbook:true}", DungeonEntryData.class));
        assertEquals(List.of(1, 3, 50, 99), DungeonHandbook.entries(null, 3, Instant.now()).stream()
                .map(DailyDungeonEntryInfo::getDungeonEntryConfigId).toList());
    }

    @Test
    void rotationChangesAtChinaFourAmWithoutMutatingTheSharedPoint() {
        dungeon(1200, 20);
        rotation("{id:7,monday:[1100,1100],tuesday:[1200],sunday:[1100,1200]}");
        var point = point("{id:48,dungeonIds:[9999],dungeonRandomList:[7]}");
        var before = Instant.parse("2026-10-26T19:59:59Z");
        var after = before.plusSeconds(1);
        assertEquals(List.of(1100), DungeonHandbook.dungeons(point, before));
        assertEquals(List.of(1200), DungeonHandbook.dungeons(point, after));
        assertEquals(1200, DungeonHandbook.entries(null, 3, after).get(0).getRecommendDungeonId());
        assertArrayEquals(new int[] {9999}, point.getDungeonIds());
    }

    @Test
    void sundayContainsAllConfiguredRotationChoicesUntilMondayFourAm() {
        dungeon(1200, 20);
        rotation("{id:7,monday:[1100],sunday:[1100,1200]}");
        var point = point("{id:48,dungeonRandomList:[7]}");
        assertEquals(List.of(1100, 1200), DungeonHandbook.dungeons(point, Instant.parse("2026-10-25T19:59:59Z")));
        assertEquals(List.of(1100), DungeonHandbook.dungeons(point, Instant.parse("2026-10-25T20:00:00Z")));
    }

    @Test
    void missingRotationCannotTurnScheduleOrStaleDungeonIdsIntoPlayableEntries() {
        var point = point("{id:48,dungeonIds:[1100],dungeonRandomList:[1100]}");
        assertTrue(DungeonHandbook.dungeons(point, Instant.now()).isEmpty());
        assertTrue(DungeonHandbook.entries(null, 3, Instant.now()).isEmpty());
        rotation("{id:1100,monday:[1100]}");
        assertTrue(DungeonHandbook.dungeons(point, Instant.parse("2026-10-26T20:00:00Z")).isEmpty());
    }

    @Test
    void invalidFixedDungeonsAreOmittedAndDuplicateIdsAreCollapsed() {
        var point = point("{id:48,dungeonIds:[0,-1,9999,1100,1100]}");
        assertEquals(List.of(1100), DungeonHandbook.dungeons(point, Instant.now()));
    }

    @Test
    void portalAndHandbookUseTheSameLiveDailyRotation() throws Exception {
        rotation("{id:7,monday:[1100],tuesday:[1100],wednesday:[1100],thursday:[1100],friday:[1100],saturday:[1100],sunday:[1100]}");
        var point = point("{id:48,dungeonIds:[9999],dungeonRandomList:[7]}");
        var portal = emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp.parseFrom(
                new PacketDungeonEntryInfoRsp(point, null).getData());
        var book = GetDailyDungeonEntryInfoRsp.parseFrom(new PacketGetDailyDungeonEntryInfoRsp(3).getData());
        assertEquals(List.of(1100), portal.getDungeonEntryListList().stream().map(p -> p.getDungeonId()).toList());
        assertEquals(portal.getDungeonEntryList(0), book.getDailyDungeonInfoList(0).getRecommendDungeonEntryInfo());
    }

    @Test
    void weeklyBossHandbookUsesRealDiscountCountersInsteadOfClaimedOrFree() throws Exception {
        try (var environment = new AbilityTestFixture()) {
            var player = new InvestigationRewardTest.ClaimPlayer();
            player.setWeeklyBossChestNum(2);
            GameData.getDungeonDataMap().put(1100, gson.fromJson("{id:1100,subType:'DUNGEON_SUB_BOSS'}", DungeonData.class));
            var entry = DungeonHandbook.entries(player, 3, Instant.now()).get(0).getRecommendDungeonEntryInfo();
            assertEquals(1100, entry.getDungeonId());
            assertEquals(2, entry.getBossChestNum());
            assertEquals(3, entry.getMaxBossChestNum());
            assertEquals(30, entry.getWeeklyBossResinDiscountInfo().getResinCost());
            assertFalse(entry.getIsPassed());
        }
    }

    @Test
    void packagedResourcesProduceARealCatalogueWithMatchingPortalRecommendations() throws Exception {
        var root = Path.of("resources");
        for (var row : gson.fromJson(Files.readString(root.resolve("ExcelBinOutput/DungeonEntryExcelConfigData.json")), DungeonEntryData[].class))
            GameData.getDungeonEntryDataMap().put(row.getId(), row);
        for (var row : gson.fromJson(Files.readString(root.resolve("ExcelBinOutput/DungeonExcelConfigData.json")), DungeonData[].class))
            GameData.getDungeonDataMap().put(row.getId(), row);
        for (var row : gson.fromJson(Files.readString(root.resolve("ExcelBinOutput/DailyDungeonConfigData.json")), DailyDungeonData[].class)) {
            row.onLoad();
            GameData.getDailyDungeonDataMap().put(row.getId(), row);
        }
        var json = com.google.gson.JsonParser.parseString(Files.readString(root.resolve("BinOutput/Scene/Point/scene3_point.json"))).getAsJsonObject();
        for (var row : json.getAsJsonObject("points").entrySet()) {
            var point = gson.fromJson(row.getValue(), PointData.class);
            point.setId(Integer.parseInt(row.getKey()));
            GameData.getScenePointEntryMap().put((3 << 16) + point.getId(), new ScenePointEntry(3, point));
        }
        var now = Instant.parse("2026-10-29T20:00:00Z");
        var entries = DungeonHandbook.entries(null, 3, now);
        assertTrue(entries.size() >= 40, "the packaged handbook must contain real domains");
        assertTrue(entries.stream().anyMatch(e -> e.getDungeonEntryConfigId() == 1));
        for (var entry : entries) {
            assertEquals(entry.getRecommendDungeonId(), entry.getRecommendDungeonEntryInfo().getDungeonId());
            assertEquals(entry.getRecommendDungeonId(), entry.getHaoiogcmaim(0));
            assertTrue(DungeonHandbook.dungeons(GameData.getScenePointEntryById(3, entry.getDungeonEntryId()).getPointData(), now)
                    .containsAll(entry.getHaoiogcmaimList()));
        }
    }
}
