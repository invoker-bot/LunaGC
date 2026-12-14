package emu.grasscutter.game.quest;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.WorldWatcherData;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.WorldWatcherEntryOuterClass.WorldWatcherEntry;
import emu.grasscutter.net.proto.WorldWatcherInfoUpdateNotifyOuterClass.WorldWatcherInfoUpdateNotify;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.junit.jupiter.api.*;

class WorldWatchersTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private final Gson gson = new Gson();
    private final Map<Integer, WorldWatcherData> previous = new HashMap<>();
    private final Map<Integer, QuestData> savedQuests = new HashMap<>();
    private Map<Integer, GameQuest> children;
    private Map<Integer, GameMainQuest> parents;
    private final List<BasePacket> packets = new ArrayList<>();
    private Player player;

    @BeforeAll
    static void initialize() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
    }

    @BeforeEach
    void prepare() {
        previous.putAll(GameData.getWorldWatcherDataMap());
        GameData.getWorldWatcherDataMap().clear();
        player = new Player() {
            @Override
            public void sendPacket(BasePacket packet) {
                packets.add(packet);
            }
        };
        parents = player.getQuestManager().getMainQuests();
        children = new HashMap<>();
        parents.put(999001, new GameMainQuest() {
            @Override
            public Map<Integer, GameQuest> getChildQuests() {
                return children;
            }
        });
        for (int id : List.of(1, 2, 12, 13)) {
            var row = gson.fromJson("{mainId:999001,subId:" + id + "}", QuestData.class);
            savedQuests.put(id, GameData.getQuestDataMap().put(id, row));
        }
    }

    @AfterEach
    void restore() {
        GameData.getWorldWatcherDataMap().clear();
        GameData.getWorldWatcherDataMap().putAll(previous);
        savedQuests.forEach((id, row) -> {
            if (row == null) GameData.getQuestDataMap().remove(id.intValue());
            else GameData.getQuestDataMap().put(id.intValue(), row);
        });
    }

    private void add(int id, String type, int total, String ids) {
        var row = gson.fromJson("""
                {"id":%d, "progress":%d, "triggerConfig":{
                    "triggerType":"TRIGGER_%s", "paramList":["%s","","",""]}}
                """.formatted(id, total, type, ids), WorldWatcherData.class);
        row.onLoad();
        GameData.getWorldWatcherDataMap().put(id, row);
    }

    private void complete(int id) {
        children.computeIfAbsent(id, ignored -> new GameQuest()).setState(QuestState.QUEST_STATE_FINISHED);
    }

    private void completeParent(int id) {
        parents.put(id, new GameMainQuest() {
            @Override
            public boolean isFinished() {
                return true;
            }
        });
    }

    @Test
    void genuineCompletionsAreSortedAndDoNotClaimAnyReward() throws Exception {
        add(91, "FINISH_QUEST_OR", 2, "1,2");
        add(90, "FINISH_QUEST_AND", 1, "1,2");
        add(72, "FINISH_QUEST_OR", 1, "1,2");
        add(87, "FINISH_PARENT_QUEST_AND", 1, "1");
        complete(1);
        children.put(2, new GameQuest());
        children.get(2).setState(QuestState.QUEST_STATE_UNFINISHED);
        assertEquals(List.of(72, 91), WorldWatchers.snapshot(player).stream()
                .map(WorldWatcherEntry::getWatcherId).toList());
        assertEquals(1, WorldWatchers.snapshot(player).get(1).getCurProgress());
        assertEquals(2, WorldWatchers.snapshot(player).get(1).getTotalProgress());
        complete(2);
        completeParent(1);
        var entries = WorldWatchers.snapshot(player);
        assertEquals(List.of(72, 87, 90, 91), entries.stream().map(WorldWatcherEntry::getWatcherId).toList());
        assertEquals(List.of(1, 1, 1, 2), entries.stream().map(WorldWatcherEntry::getCurProgress).toList());
        assertFalse(entries.stream().anyMatch(WorldWatcherEntry::getIsTakenReward));
        assertTrue(packets.isEmpty());
        if (!V72) {
            assertEquals(22528, new PacketWorldWatcherAllDataNotify(player).getOpcode());
            return;
        }
        assertEquals(5579, new PacketBeyondHandbookDataNotify(player).getOpcode());
        var packet = new PacketWorldWatcherAllDataNotify(player);
        assertEquals(932, packet.getOpcode());
        var doc = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(6), doc.asMap().keySet());
        var row = UnknownFieldSet.parseFrom(doc.getField(6).getLengthDelimitedList().get(3));
        assertEquals(Set.of(4, 14, 15), row.asMap().keySet());
        assertEquals(List.of(91L), row.getField(14).getVarintList());
        assertEquals(List.of(2L), row.getField(4).getVarintList());
        assertEquals(List.of(2L), row.getField(15).getVarintList());
    }

    @Test
    void updateIsLimitedToTheMatchingParentOrChild() throws Exception {
        add(3, "FINISH_QUEST_AND", 1, "12");
        add(4, "FINISH_PARENT_QUEST_AND", 1, "12");
        add(5, "FINISH_QUEST_AND", 1, "13");
        complete(12);
        complete(13);
        completeParent(12);
        WorldWatchers.questFinished(player, 15, true);
        assertTrue(packets.isEmpty());
        WorldWatchers.questFinished(player, 12, false);
        WorldWatchers.questFinished(player, 12, true);
        assertEquals(V72 ? 2 : 0, packets.size());
        for (int i = 0; i < packets.size(); i++) {
            assertEquals(6688, packets.get(i).getOpcode());
            var doc = UnknownFieldSet.parseFrom(packets.get(i).getData());
            assertEquals(Set.of(1), doc.asMap().keySet());
            var update = WorldWatcherInfoUpdateNotify.parseFrom(packets.get(i).getData());
            assertEquals(1, update.getWatcherListCount());
            assertEquals(3 + i, update.getWatcherList(0).getWatcherId());
        }
    }

    @Test
    void unsupportedOrCorruptDefinitionsCannotCreateProgress() {
        add(1, "FINISH_QUEST_OR", 2, "1,1");
        add(2, "FINISH_QUEST_AND", 1, "1,");
        add(3, "FINISH_QUEST_AND", 1, "1,x");
        add(4, "COMBAT_CONFIG_COMMON", 1, "1");
        add(5, "FINISH_QUEST_OR", 2, "1");
        add(6, "FINISH_QUEST_AND", 0, "1");
        add(7, "FINISH_QUEST_OR", 1, "1,-1");
        complete(1);
        assertTrue(WorldWatchers.snapshot(player).isEmpty());
        WorldWatchers.questFinished(player, 1, false);
        assertTrue(packets.isEmpty());
    }
}
