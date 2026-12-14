package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.codex.CodexAnimalData;
import emu.grasscutter.data.excels.codex.CodexAnimalData.CountType;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CodexDataFullNotifyOuterClass.CodexDataFullNotify;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumReqOuterClass.QueryCodexMonsterBeKilledNumReq;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumRspOuterClass.QueryCodexMonsterBeKilledNumRsp;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.JsonUtils;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;

class AnimalCodexProfileTest {
    private AbilityTestFixture fixture;
    private Map<Integer, CodexAnimalData> previous;
    private static final Path RESOURCE = Path.of("resources/ExcelBinOutput/AnimalCodexExcelConfigData.json");
    private static final int KILL = 1101, CAPTURE = 1102, FISH = 1103, NONE = 1104, DISABLED = 1105;

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        previous = new HashMap<>(GameData.getCodexAnimalDataMap());
        GameData.getCodexAnimalDataMap().clear();
        animal(KILL, "KILL", false);
        animal(CAPTURE, "CAPTURE", false);
        animal(FISH, "FISH", false);
        animal(NONE, "NONE", false);
        animal(DISABLED, "KILL", true);
    }

    @AfterEach
    void restore() {
        GameData.getCodexAnimalDataMap().clear();
        GameData.getCodexAnimalDataMap().putAll(previous);
        fixture.close();
    }

    private void animal(int id, String type, boolean disabled) {
        GameData.getCodexAnimalDataMap().put(id, JsonUtils.decode("{\"id\":" + id
                + ",\"isDisuse\":" + disabled + ",\"countType\":\"CODEX_COUNT_TYPE_" + type + "\"}",
                CodexAnimalData.class));
    }

    private void event(int id, CountType type) {
        var data = JsonUtils.decode("{\"id\":" + id + ",\"type\":\"MONSTER_ENV_ANIMAL\",\"equips\":[]}",
                MonsterData.class);
        var target = new EntityMonster(fixture.scene, data, new Position(), new Position(), 1) {
            @Override public void initAbilities() {}
            @Override public void recalcStats() {}
        };
        fixture.player.getCodex().checkAnimal(target, type);
    }

    @Test
    void everyDeclaredResourceTypeSurvivesDecoding() throws Exception {
        var rows = JsonParser.parseString(Files.readString(RESOURCE)).getAsJsonArray();
        assertFalse(rows.isEmpty());
        var types = new HashSet<String>();
        for (var raw : rows) {
            var row = raw.getAsJsonObject();
            if (!row.has("countType")) continue;
            var decoded = JsonUtils.decode(row.toString(), CodexAnimalData.class);
            var name = row.get("countType").getAsString();
            assertNotNull(decoded.getCountType(), name + " in " + decoded.getId());
            assertEquals(name, decoded.getCountType().name());
            types.add(name);
        }
        assertTrue(types.containsAll(Set.of("CODEX_COUNT_TYPE_KILL", "CODEX_COUNT_TYPE_CAPTURE",
                "CODEX_COUNT_TYPE_FISH", "CODEX_COUNT_TYPE_NONE")));
    }

    @Test
    void anOrdinaryDefeatCannotIncreaseFishCaptureOrUncountedStatistics() {
        for (int id : List.of(KILL, CAPTURE, FISH, NONE, DISABLED)) event(id, CountType.CODEX_COUNT_TYPE_KILL);
        var counts = fixture.player.getCodex().getUnlockedAnimal();
        assertEquals(1, counts.get(KILL));
        assertFalse(counts.containsKey(CAPTURE));
        assertFalse(counts.containsKey(FISH));
        assertEquals(0, counts.getOrDefault(NONE, 0));
        assertFalse(counts.containsKey(DISABLED));
    }

    @Test
    void countsCannotOverflowOrKeepANegativeLegacyOffset() {
        var counts = fixture.player.getCodex().getUnlockedAnimal();
        counts.put(KILL, Integer.MAX_VALUE);
        event(KILL, CountType.CODEX_COUNT_TYPE_KILL);
        assertEquals(Integer.MAX_VALUE, counts.get(KILL));
        counts.put(KILL, -9);
        event(KILL, CountType.CODEX_COUNT_TYPE_KILL);
        assertEquals(1, counts.get(KILL));
    }

    @Test
    void fullAndIncrementalUpdatesUseRealIdsAndNeverIncludeRetiredEntries() throws Exception {
        var counts = fixture.player.getCodex().getUnlockedAnimal();
        counts.put(DISABLED, 10);
        counts.put(KILL, 5);
        var full = CodexDataFullNotify.parseFrom(new PacketCodexDataFullNotify(fixture.player).getData());
        assertEquals(8, full.getTypeDataListCount());
        for (var data : full.getTypeDataListList()) {
            assertEquals(data.getCodexIdListCount(), data.getHaveViewedListCount());
            if (data.getTypeValue() == 3) assertEquals(List.of(KILL), data.getCodexIdListList());
        }
        if (BuildConfig.VERSION.equals("7.2.0")) {
            assertEquals(26852, PacketOpcodes.CodexDataFullNotify);
            assertEquals(27062, PacketOpcodes.CodexDataUpdateNotify);
            assertEquals(Set.of(2), UnknownFieldSet.parseFrom(full.toByteArray()).asMap().keySet());
            var change = UnknownFieldSet.parseFrom(new PacketCodexDataUpdateNotify(3, KILL).getData());
            assertEquals(List.of(3L), change.getField(9).getVarintList());
            assertEquals(List.of((long) KILL), change.getField(10).getVarintList());
        }
    }

    @Test
    void alignedWireRowsPreserveOrderDuplicatesAndExplicitZerosWithoutChangingProgress() throws Exception {
        var counts = fixture.player.getCodex().getUnlockedAnimal();
        counts.putAll(Map.of(KILL, 3, FISH, 7, CAPTURE, 5, NONE, 42, DISABLED, 8, 9001, 80));
        var before = new HashMap<>(counts);
        var ids = List.of(KILL, 9001, DISABLED, CAPTURE, FISH, NONE, FISH);
        var packet = new PacketQueryCodexMonsterBeKilledNumRsp(fixture.player, ids);
        var msg = QueryCodexMonsterBeKilledNumRsp.parseFrom(packet.getData());
        assertEquals(List.of(KILL, CAPTURE, FISH, NONE, FISH), msg.getCodexIdListList());
        assertEquals(List.of(3, 0, 7, 0, 7), msg.getBeKilledNumListList());
        assertEquals(List.of(0, 5, 0, 0, 0), msg.getBeCapturedNumListList());
        assertEquals(before, counts);
        if (BuildConfig.VERSION.equals("7.2.0")) {
            assertEquals(2690, PacketOpcodes.QueryCodexMonsterBeKilledNumReq);
            assertEquals(23251, packet.getOpcode());
            assertEquals(8, QueryCodexMonsterBeKilledNumReq.CODEX_ID_LIST_FIELD_NUMBER);
            var wire = UnknownFieldSet.parseFrom(packet.getData());
            assertEquals(Set.of(3, 9, 10), wire.asMap().keySet());
            assertArrayEquals(new byte[] {3, 0, 7, 0, 7}, wire.getField(10).getLengthDelimitedList().get(0).toByteArray());
            assertArrayEquals(new byte[] {0, 5, 0, 0, 0}, wire.getField(3).getLengthDelimitedList().get(0).toByteArray());
        }
    }
}
