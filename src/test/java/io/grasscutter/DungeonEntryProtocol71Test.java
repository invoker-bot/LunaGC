package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.dungeon.DungeonData;
import emu.grasscutter.net.proto.DungeonEntryInfoOuterClass.DungeonEntryInfo;
import emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp;
import emu.grasscutter.net.proto.WeeklyBossResinDiscountInfoOuterClass.WeeklyBossResinDiscountInfo;
import emu.grasscutter.net.proto._InvestigationMonsterDetailOuterClass._InvestigationMonsterDetail;
import emu.grasscutter.server.packet.send.PacketDungeonEntryInfoRsp;

import org.junit.jupiter.api.*;

import java.io.ByteArrayOutputStream;
import java.util.*;

/**
 * Raw client tags, independent of the generated field constants, and actual entry packet builders.
 */
class DungeonEntryProtocol71Test {
    private AbilityTestFixture environment;
    private InvestigationRewardTest.ClaimPlayer player;
    private final Gson gson = new Gson();
    private Map<Integer, DungeonData> oldDungeons;

    @BeforeEach
    void prepare() throws Exception {
        environment = new AbilityTestFixture();
        player = new InvestigationRewardTest.ClaimPlayer();
        oldDungeons = new HashMap<>(GameData.getDungeonDataMap());
        GameData.getDungeonDataMap().clear();
        GameData.getDungeonDataMap()
                .put(
                        2021,
                        gson.fromJson("{id:2021,subType:'DUNGEON_SUB_BOSS'}", DungeonData.class));
        GameData.getDungeonDataMap()
                .put(4300, gson.fromJson("{id:4300,type:'DUNGEON_PLOT'}", DungeonData.class));
    }

    @AfterEach
    void close() {
        GameData.getDungeonDataMap().clear();
        GameData.getDungeonDataMap().putAll(oldDungeons);
        environment.close();
    }

    private static Map<Integer, Integer> uints(byte[] bytes) throws Exception {
        var input = CodedInputStream.newInstance(bytes);
        var values = new HashMap<Integer, Integer>();
        int tag;
        while ((tag = input.readTag()) != 0) {
            if ((tag & 7) == 0) values.put(tag >>> 3, input.readUInt32());
            else input.skipField(tag);
        }
        return values;
    }

    private static byte[] scalars(Map<Integer, Integer> values) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var output = CodedOutputStream.newInstance(bytes);
        for (var entry : new TreeMap<>(values).entrySet())
            output.writeUInt32(entry.getKey(), entry.getValue());
        output.flush();
        return bytes.toByteArray();
    }

    @Test
    void entryDescriptorMatchesTheClientsWriterOffsetsAndTags() {
        var descriptor = DungeonEntryInfo.getDescriptor();
        for (var entry :
                Map.of(
                                "max_boss_chest_num",
                                forVersion(4, 5),
                                "dungeon_id",
                                forVersion(15, 1),
                                "boss_chest_num",
                                forVersion(10, 15),
                                "next_refresh_time",
                                forVersion(2, 9),
                                "weekly_boss_resin_discount_info",
                                forVersion(3, 7),
                                "is_passed",
                                forVersion(12, 11))
                        .entrySet())
            assertEquals(
                    entry.getValue(),
                    descriptor.findFieldByName(entry.getKey()).getNumber(),
                    entry.getKey());
        assertNull(descriptor.findFieldByNumber(50000));
        assertNull(descriptor.findFieldByNumber(50001));
    }

    @Test
    void aNativeEntryFixtureDoesNotTurnTheDungeonIdIntoTheClaimCount() throws Exception {
        var entry =
                DungeonEntryInfo.parseFrom(fixture("2003500278e50f", "2803780208e50f"));
        assertEquals(2021, entry.getDungeonId());
        assertEquals(2, entry.getBossChestNum());
        assertEquals(3, entry.getMaxBossChestNum());
    }

    @Test
    void serializedEntryNamesUseNativeTagsInsteadOfCompatibilityPlaceholders() throws Exception {
        var entry =
                DungeonEntryInfo.newBuilder()
                        .setDungeonId(2021)
                        .setBossChestNum(2)
                        .setMaxBossChestNum(3)
                        .build();
        assertEquals(Map.of(forVersion(4, 5), 3, forVersion(10, 15), 2, forVersion(15, 1), 2021), uints(entry.toByteArray()));
    }

    @Test
    void weeklyBossPacketSendsNativeIdCountersAndTheNextResinCost() throws Exception {
        player.setWeeklyBossChestNum(2);
        var point = gson.fromJson("{id:11,dungeonIds:[2021]}", PointData.class);
        var packet = new PacketDungeonEntryInfoRsp(point, player);
        var reply = DungeonEntryInfoRsp.parseFrom(packet.getData());
        var entry = reply.getDungeonEntryList(0);
        assertEquals(Map.of(forVersion(4, 5), 3, forVersion(10, 15), 2, forVersion(15, 1), 2021), uints(entry.toByteArray()));
        var discount = entry.getWeeklyBossResinDiscountInfo();
        assertEquals(1, discount.getDiscountNum());
        assertEquals(30, discount.getResinCost());
        assertEquals(60, discount.getOriginalResinCost());
    }

    @Test
    void anOrdinaryDungeonPacketStillUsesTheNativeDungeonIdTag() throws Exception {
        var point = gson.fromJson("{id:11,dungeonIds:[4300]}", PointData.class);
        var reply =
                DungeonEntryInfoRsp.parseFrom(
                        new PacketDungeonEntryInfoRsp(point, player).getData());
        assertEquals(Map.of(forVersion(15, 1), 4300), uints(reply.getDungeonEntryList(0).toByteArray()));
    }

    @Test
    void questAdditionalEntriesUseTheSameNativeFields() throws Exception {
        var point = gson.fromJson("{id:11,dungeonIds:[4300]}", PointData.class);
        var reply =
                DungeonEntryInfoRsp.parseFrom(
                        new PacketDungeonEntryInfoRsp(point, List.of(2021), player).getData());
        assertEquals(2, reply.getDungeonEntryListCount());
        assertEquals(Map.of(forVersion(15, 1), 4300), uints(reply.getDungeonEntryList(0).toByteArray()));
        assertEquals(Map.of(forVersion(4, 5), 3, forVersion(15, 1), 2021), uints(reply.getDungeonEntryList(1).toByteArray()));
    }

    @Test
    void monsterDetailDescriptorHasAllFourteenNativeFields() {
        var expected =
                Map.ofEntries(
                        Map.entry(forVersion("is_area_locked", "OKONOKLEMPP"), forVersion(1, 3)),
                        Map.entry("resin", forVersion(2, 9)),
                        Map.entry("is_alive", forVersion(3, 6)),
                        Map.entry("refresh_interval", forVersion(4, 11)),
                        Map.entry("next_boss_chest_refresh_time", forVersion(5, 13)),
                        Map.entry("boss_chest_num", forVersion(6, 2)),
                        Map.entry("pos", forVersion(7, 12)),
                        Map.entry("next_refresh_time", forVersion(8, 7)),
                        Map.entry("max_boss_chest_num", forVersion(9, 14)),
                        Map.entry("_map_layer_id", forVersion(10, 8)),
                        Map.entry("level", forVersion(11, 5)),
                        Map.entry("_monster_config", forVersion(12, 15)),
                        Map.entry("weekly_boss_resin_discount_info", forVersion(13, 10)),
                        Map.entry(forVersion("_is_respawning", "GEGHNACDCDL"), forVersion(15, 4)));
        var descriptor = _InvestigationMonsterDetail.getDescriptor();
        assertEquals(14, descriptor.getFields().size());
        for (var entry : expected.entrySet())
            assertEquals(
                    entry.getValue(),
                    descriptor.findFieldByName(entry.getKey()).getNumber(),
                    entry.getKey());
        assertTrue(descriptor.getFields().stream().allMatch(field -> field.getNumber() < 50000));
    }

    @Test
    void nativeMonsterClaimCountersShareTheEntryMeaningWithDifferentTags() throws Exception {
        var detail = _InvestigationMonsterDetail.parseFrom(scalars(Map.of(forVersion(6, 2), 2, forVersion(9, 14), 3)));
        assertEquals(2, detail.getBossChestNum());
        assertEquals(3, detail.getMaxBossChestNum());
        assertEquals(
                Map.of(forVersion(6, 2), 2, forVersion(9, 14), 3),
                uints(
                        _InvestigationMonsterDetail.newBuilder()
                                .setBossChestNum(2)
                                .setMaxBossChestNum(3)
                                .build()
                                .toByteArray()));
    }

    @Test
    void nativeMonsterFlagsDoNotDisappearIntoUnknownFields() throws Exception {
        var flags = V72 ? Map.of(3, 1, 4, 1, 6, 1) : Map.of(1, 1, 3, 1, 15, 1);
        var detail = _InvestigationMonsterDetail.parseFrom(scalars(flags));
        assertTrue(detail.getIsAlive());
        assertTrue(detail.getUnknownFields().asMap().isEmpty());
        var builder = _InvestigationMonsterDetail.newBuilder();
        for (int tag : flags.keySet()) {
            var field = _InvestigationMonsterDetail.getDescriptor().findFieldByNumber(tag);
            assertEquals(true, detail.getField(field));
            builder.setField(field, true);
        }
        assertEquals(flags, uints(builder.build().toByteArray()));
    }

    @Test
    void nativeMonsterRefreshTimesDoNotDisappearIntoUnknownFields() throws Exception {
        var expected = Map.of(forVersion(4, 11), 600, forVersion(5, 13), 1700001000, forVersion(8, 7), 1700000000);
        var detail = _InvestigationMonsterDetail.parseFrom(scalars(expected));
        assertEquals(600, detail.getRefreshInterval());
        assertEquals(1700001000, detail.getNextBossChestRefreshTime());
        assertEquals(1700000000, detail.getNextRefreshTime());
        assertEquals(
                expected,
                uints(
                        _InvestigationMonsterDetail.newBuilder()
                                .setRefreshInterval(600)
                                .setNextBossChestRefreshTime(1700001000)
                                .setNextRefreshTime(1700000000)
                                .build()
                                .toByteArray()));
    }

    @Test
    void weeklyDiscountAndKnownMonsterFieldsKeepTheirExistingNativeTags() throws Exception {
        var discount =
                WeeklyBossResinDiscountInfo.newBuilder()
                        .setDiscountNum(1)
                        .setDiscountNumLimit(3)
                        .setResinCost(30)
                        .setOriginalResinCost(60)
                        .build();
        assertEquals(Map.of(1, 1, 2, 3, 3, 30, 4, 60), uints(discount.toByteArray()));
        var detail =
                _InvestigationMonsterDetail.newBuilder()
                        .setResin(40)
                        .setLevel(91)
                        .setMapLayerId(3)
                        .setIsAlive(true)
                        .setWeeklyBossResinDiscountInfo(discount)
                        .build();
        assertEquals(V72 ? Map.of(9, 40, 6, 1, 8, 3, 5, 91) : Map.of(2, 40, 3, 1, 10, 3, 11, 91), uints(detail.toByteArray()));
        var decoded = _InvestigationMonsterDetail.parseFrom(detail.toByteArray());
        assertEquals(discount, decoded.getWeeklyBossResinDiscountInfo());
    }
}
