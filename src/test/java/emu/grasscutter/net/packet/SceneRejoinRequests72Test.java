package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SceneRejoinRequests72Test {
    private static GameServerPacketHandler dispatcher;
    private final List<BasePacket> sent = new ArrayList<>();
    private final byte[] header = PacketHead.newBuilder().setClientSequenceId(91).build().toByteArray();
    private GameSession session;

    @BeforeAll
    static void init() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        Class.forName("emu.grasscutter.Grasscutter");
        dispatcher = new GameServerPacketHandler(PacketHandler.class);
    }

    @BeforeEach
    void attach() {
        session = new GameSession(null) {
            @Override
            public void send(BasePacket packet) {
                sent.add(packet);
            }
        };
        session.setPlayer(new Player());
        session.getPlayer().setUid(10047);
        session.getPlayer().setSceneId(3);
        session.setState(GameSession.SessionState.ACTIVE);
    }

    private void request(int op, byte... payload) {
        sent.clear();
        dispatcher.handle(session, op, header, payload);
    }

    private UnknownFieldSet reply(int opcode, int count) throws Exception {
        assertEquals(count, sent.size());
        var reply = sent.get(0);
        assertEquals(opcode, reply.getOpcode());
        assertEquals(91, PacketHead.parseFrom(reply.getHeader()).getClientSequenceId());
        return UnknownFieldSet.parseFrom(reply.getData());
    }

    @ParameterizedTest
    @CsvSource({"20856,25684,10", "29401,27248,5"})
    void openingTheStatueMapAnswersEachQueryOnceWithItsOwnSequence(int req, int rsp, int retcode)
            throws Exception {
        for (int i = 0; i < 2; i++) {
            request(req);
            assertTrue(reply(rsp, 1).asMap().isEmpty());
        }
        request(req, (byte) 8, (byte) 1);
        var invalid = reply(rsp, 1);
        assertEquals(Set.of(retcode), invalid.asMap().keySet());
        assertNotEquals(0, invalid.getField(retcode).getVarintList().get(0));
        session.getPlayer().setSceneId(0);
        request(req);
        assertEquals(Set.of(retcode), reply(rsp, 1).asMap().keySet());
        session.setState(GameSession.SessionState.WAITING_FOR_LOGIN);
        request(req);
        assertTrue(sent.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({"5863,23086,1", "7253,29292,3"})
    void noActivePlayRestoresEmptyStateWithoutStartingOrSettlingAnything(int req, int rsp, int tag)
            throws Exception {
        for (int i = 0; i < 2; i++) {
            request(req);
            assertTrue(reply(rsp, 1).asMap().isEmpty());
        }
        request(req, (byte) 8, (byte) 1);
        assertEquals(Set.of(tag), reply(rsp, 1).asMap().keySet());
        session.getPlayer().setSceneId(0);
        request(req);
        assertEquals(Set.of(tag), reply(rsp, 1).asMap().keySet());
    }

    @Test
    void clearingAnInvestigationReturnsAnAckAndAnIndependentEmptyList() throws Exception {
        request(9469);
        assertTrue(reply(6381, 2).asMap().isEmpty());
        assertEquals(7240, sent.get(1).getOpcode());
        assertArrayEquals(new byte[0], sent.get(1).getData());
        request(9469, (byte) 98, (byte) 1, (byte) 'a');
        var fields = reply(6381, 2);
        assertEquals(Set.of(2), fields.asMap().keySet());
        assertEquals("a", fields.getField(2).getLengthDelimitedList().get(0).toStringUtf8());
        assertEquals(7240, sent.get(1).getOpcode());
        assertArrayEquals(new byte[] {98, 1, 'a'}, sent.get(1).getData());
    }

    @Test
    void malformedOrUnsupportedTargetsCannotInventOrClearResourceMarkers() throws Exception {
        for (var payload : List.of(new byte[] {80, 27}, new byte[] {98, 2, 1}, new byte[] {8, 1})) {
            request(9469, payload);
            assertEquals(Set.of(14), reply(6381, 1).asMap().keySet());
        }
    }

    @Test
    void archiveRefreshClearsOnlyTheCreatorListAndHasNoSyntheticRetcode() throws Exception {
        for (int i = 0; i < 2; i++) {
            request(2280);
            assertEquals(1, sent.size());
            assertEquals(22036, sent.get(0).getOpcode());
            assertArrayEquals(new byte[0], sent.get(0).getData());
        }
        request(2280, (byte) 8, (byte) 1);
        assertTrue(sent.isEmpty());
        assertEquals(10047, session.getPlayer().getUid());
        assertEquals(3, session.getPlayer().getSceneId());
    }

    @Test
    void sceneStateRefreshDoesNotAcknowledgeAnUpdateOrSendOtherPlayersData() throws Exception {
        request(3486);
        assertTrue(reply(9029, 1).asMap().isEmpty());
        request(3486, (byte) 8, (byte) 1);
        assertEquals(Set.of(6), reply(9029, 1).asMap().keySet());
        session.getPlayer().setSceneId(0);
        request(3486);
        assertEquals(Set.of(6), reply(9029, 1).asMap().keySet());
    }

    @ParameterizedTest
    @CsvSource({"2343,2359", "6151,6112"})
    void navigationTimersAreAcknowledgedWithoutTouchingTheScene(int request, int response)
            throws Exception {
        session.getPlayer().setEnterSceneToken(107);
        for (int i = 0; i < 2; i++) {
            request(request);
            assertTrue(reply(response, 1).asMap().isEmpty());
        }
        request(request, (byte) 8, (byte) 1);
        var fields = reply(response, 1);
        assertEquals(Set.of(9), fields.asMap().keySet());
        assertNotEquals(0L, fields.getField(9).getVarintList().get(0).longValue());
        assertEquals(107, session.getPlayer().getEnterSceneToken());
        assertEquals(3, session.getPlayer().getSceneId());
    }

    @Test
    void handshakeBeforeAuthenticationCannotReadAnyOfTheSceneSnapshots() {
        session.setState(GameSession.SessionState.WAITING_FOR_LOGIN);
        for (int op : List.of(9469, 5863, 7253, 2280, 3486, 2343, 6151)) {
            request(op);
            assertTrue(sent.isEmpty());
        }
    }
}
