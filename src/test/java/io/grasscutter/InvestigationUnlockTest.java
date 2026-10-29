package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PlayerInvestigationAllInfoNotifyOuterClass.PlayerInvestigationAllInfoNotify;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetOpenStateReqOuterClass.SetOpenStateReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerSetOpenStateReq;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Original handbook/open-state rows, including the client-owned default for Mondstadt. */
class InvestigationUnlockTest extends QuestTestFixture {
    private Map<Integer, InvestigationData> chapters;
    private Map<Integer, InvestigationTargetData> targets;
    private Map<Integer, OpenStateData> states;
    private List<OpenStateData> stateList;

    @BeforeEach
    void setupBook() throws Exception {
        chapters = new HashMap<>(GameData.getInvestigationDataMap());
        targets = new HashMap<>(GameData.getInvestigationTargetDataMap());
        states = new HashMap<>(GameData.getOpenStateDataMap());
        stateList = new ArrayList<>(GameData.getOpenStateList());
        GameData.getInvestigationDataMap().clear();
        GameData.getInvestigationTargetDataMap().clear();
        GameData.getOpenStateDataMap().clear();
        GameData.getOpenStateList().clear();
        var root = Path.of("resources/ExcelBinOutput");
        for (var row : gson.fromJson(Files.readString(root.resolve("InvestigationConfigData.json")), InvestigationData[].class))
            GameData.getInvestigationDataMap().put(row.getId(), row);
        for (var row : gson.fromJson(Files.readString(root.resolve("InvestigationTargetConfigData.json")), InvestigationTargetData[].class))
            GameData.getInvestigationTargetDataMap().put(row.getId(), row);
        for (var row : gson.fromJson(Files.readString(root.resolve("OpenStateConfigData.json")), OpenStateData[].class))
            if (Set.of(1100, 1101, 1102, 2801).contains(row.getId())) install(row);
        player.getOpenStates().clear();
        player.getOpenStates().put(1100, 1);
        player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 11);
        player.setSession(new GameSession(player.server) {
            @Override public Player getPlayer() { return player; }
            @Override public void send(BasePacket packet) { player.packets.add(packet); }
        });
        player.packets.clear();
    }

    @AfterEach
    void restoreBook() throws Exception {
        drain();
        if (chapters != null) {
            GameData.getInvestigationDataMap().clear();
            GameData.getInvestigationDataMap().putAll(chapters);
            GameData.getInvestigationTargetDataMap().clear();
            GameData.getInvestigationTargetDataMap().putAll(targets);
            GameData.getOpenStateDataMap().clear();
            GameData.getOpenStateDataMap().putAll(states);
            GameData.getOpenStateList().clear();
            GameData.getOpenStateList().addAll(stateList);
        }
    }

    private void install(OpenStateData row) {
        row.onLoad();
        GameData.getOpenStateDataMap().put(row.getId(), row);
    }

    private PlayerInvestigationAllInfoNotify latestBook() throws Exception {
        var packets = player.packets.stream()
                .filter(p -> p.getOpcode() == PacketOpcodes.PlayerInvestigationAllInfoNotify).toList();
        assertFalse(packets.isEmpty(), "a changed handbook gate must publish chapters immediately");
        return PlayerInvestigationAllInfoNotify.parseFrom(packets.get(packets.size() - 1).getData());
    }

    private PlayerInvestigationAllInfoNotify loginBook() throws Exception {
        InvestigationHandbook.onPlayerLogin(player);
        return latestBook();
    }

    private boolean hasChapter(PlayerInvestigationAllInfoNotify book, int id) {
        return book.getInvestigationListList().stream().anyMatch(chapter -> chapter.getId() == id);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 11})
    void defaultMondstadtChapterIsPublishedWithoutAStoredClientFlag(int level) throws Exception {
        player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, level);
        var state = GameData.getOpenStateDataMap().get(1101);
        assertTrue(state.isDefaultState());
        assertTrue(state.isAllowClientOpen());
        assertTrue(state.getCond().isEmpty());
        var book = loginBook();
        assertTrue(hasChapter(book, 10001));
        assertEquals(Set.of(60001, 60002, 60003, 60004), book.getInvestigationTargetListList().stream()
                .filter(target -> target.getInvestigationId() == 10001)
                .map(target -> target.getQuestId()).collect(java.util.stream.Collectors.toSet()));
        assertFalse(player.getOpenStates().containsKey(1101), "reading a default does not forge a client request");
    }

    @Test
    void explicitClosedCityFlagOverridesItsResourceDefault() throws Exception {
        player.getOpenStates().put(1101, 0);
        assertFalse(hasChapter(loginBook(), 10001));
        assertEquals(0, player.getOpenStates().get(1101));
    }

    @Test
    void defaultCityCannotBypassTheManualEntryOrRankRequirement() throws Exception {
        player.getOpenStates().remove(1100);
        assertEquals(0, loginBook().getInvestigationListCount());
        player.getOpenStates().put(1100, 0);
        assertEquals(0, loginBook().getInvestigationListCount());
        player.getOpenStates().put(1100, 1);
        player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 0);
        assertFalse(hasChapter(loginBook(), 10001));
    }

    @Test
    void missingOrNonDefaultResourceDoesNotInventACityUnlock() throws Exception {
        GameData.getOpenStateDataMap().remove(1101);
        assertFalse(hasChapter(loginBook(), 10001));
        install(gson.fromJson("{id:1101,allowClientOpen:true,defaultState:false,cond:[]}", OpenStateData.class));
        assertFalse(hasChapter(loginBook(), 10001));
    }

    @Test
    void aDefaultWithANamedRequirementCannotBypassThatRequirement() throws Exception {
        install(gson.fromJson("{id:1101,allowClientOpen:true,defaultState:true,cond:[{condType:'FUTURE_GATE',param:1}]}", OpenStateData.class));
        assertFalse(hasChapter(loginBook(), 10001));
    }

    @Test
    void clientCityUnlockPublishesTheChapterWithoutRelogging() throws Exception {
        player.getOpenStates().put(1101, 0);
        new HandlerSetOpenStateReq().handle(player.getSession(), new byte[0],
                SetOpenStateReq.newBuilder().setKey(1101).setValue(1).build().toByteArray());
        drain();
        assertTrue(hasChapter(latestBook(), 10001));
        assertEquals(1, player.getOpenStates().get(1101));
    }

    @Test
    void openingManualEntryPublishesDefaultChapterImmediately() throws Exception {
        player.getOpenStates().put(1100, 0);
        player.getProgressManager().forceSetOpenState(1100, 1);
        drain();
        assertTrue(hasChapter(latestBook(), 10001));
    }

    @Test
    void rankUnlockOfEducationPublishesItsChapterImmediately() throws Exception {
        player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 16);
        player.getProgressManager().tryUnlockOpenStates();
        drain();
        assertEquals(1, player.getOpenStates().get(2801));
        assertTrue(hasChapter(latestBook(), 30001));
    }

    @Test
    void rankChangePublishesNewAdventureChapterEvenWithoutANewOpenState() throws Exception {
        assertFalse(hasChapter(loginBook(), 10004));
        player.packets.clear();
        assertTrue(player.setLevel(15));
        drain();
        assertTrue(hasChapter(latestBook(), 10004));
        assertFalse(hasChapter(latestBook(), 30001), "education still requires rank 16");
    }

    @Test
    void explicitClosingPublishesRemovalWithoutErasingProgressOrReceipts() throws Exception {
        var progress = player.getPlayerProgress().getInvestigation();
        progress.raise(60003, 8, 15);
        progress.setTargetRewardState(60005, 2);
        player.getProgressManager().forceSetOpenState(1101, 0);
        drain();
        assertFalse(hasChapter(latestBook(), 10001));
        assertEquals(8, progress.get(60003));
        assertEquals(2, progress.getTargetRewardState(60005));
    }

    @Test
    void unrelatedAndRepeatedOpenStateChangesDoNotResendTheBook() throws Exception {
        player.getOpenStates().put(1101, 1);
        player.getProgressManager().forceSetOpenState(1101, 1);
        player.getProgressManager().forceSetOpenState(7, 1);
        drain();
        assertTrue(player.packets.stream().noneMatch(p -> p.getOpcode() == PacketOpcodes.PlayerInvestigationAllInfoNotify));
    }

    @Test
    void defaultOpeningRestoresExplorationProgressWithoutCompletingUnfinishedRewards() throws Exception {
        player.getUnlockedSceneAreas(3).add(2);
        player.getUnlockedScenePoints(3).addAll(Set.of(1, 2, 3));
        var progress = player.getPlayerProgress().getInvestigation();
        progress.raise(60003, 8, 15);
        progress.setTargetRewardState(60005, 2);
        var book = loginBook();
        var first = book.getInvestigationTargetListList().stream()
                .filter(target -> target.getQuestId() == 60001).findFirst().orElseThrow();
        assertEquals(1, first.getProgress());
        assertEquals(3, progress.get(60002));
        assertEquals(8, progress.get(60003));
        assertEquals(2, progress.getTargetRewardState(60005));
        assertEquals(Retcode.RET_FAIL_VALUE, InvestigationRewards.takeTarget(player, 60003,
                () -> fail("an unfinished target must not save a claim"),
                items -> fail("an unfinished target must not grant rewards")));
    }
}
