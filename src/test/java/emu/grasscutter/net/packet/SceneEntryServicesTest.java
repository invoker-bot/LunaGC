package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.*;
import java.util.*;
import org.junit.jupiter.api.*;

class SceneEntryServicesTest {
    private final List<BasePacket> sent = new ArrayList<>();
    private final byte[] header = PacketHead.newBuilder().setClientSequenceId(83).build().toByteArray();
    private GameSession session;

    @BeforeEach
    void attach() {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var player = new Player();
        player.setSceneId(3);
        player.setUid(10047);
        session = new GameSession(null) {
            @Override public Player getPlayer() { return player; }
            @Override public void send(BasePacket packet) { sent.add(packet); }
        };
    }

    @Test
    void pathfindingEntryChecksTheRequestedScene() throws Exception {
        checkEntry(new HandlerPathfindingEnterSceneReq(), 2375, 2340, 0x60, 3);
    }

    @Test
    void toTheMoonEntryChecksTheRequestedScene() throws Exception {
        checkEntry(new HandlerToTheMoonEnterSceneReq(), 6191, 6179, 0x20, 7);
    }

    private void checkEntry(PacketHandler handler, int opcode, int reply, int tag, int retcode)
            throws Exception {
        assertEquals(opcode, handler.getClass().getAnnotation(Opcodes.class).value());
        handler.handle(session, header, new byte[] {(byte) tag, 3});
        handler.handle(session, header, new byte[] {(byte) tag, 9});
        handler.handle(session, header, new byte[0]);
        assertEquals(3, sent.size());
        for (var response : sent) {
            assertEquals(reply, response.getOpcode());
            assertEquals(83, PacketHead.parseFrom(response.getHeader()).getClientSequenceId());
        }
        assertArrayEquals(new byte[0], sent.get(0).getData());
        for (int i = 1; i < sent.size(); i++) {
            var fields = UnknownFieldSet.parseFrom(sent.get(i).getData());
            assertEquals(Set.of(retcode), fields.asMap().keySet());
            assertNotEquals(0L, fields.getField(retcode).getVarintList().get(0).longValue());
        }
        assertEquals(3, session.getPlayer().getSceneId());
    }

    @Test
    void regionSearchIdentifiesTheRequesterWithoutInventingEvents() throws Exception {
        var handler = new HandlerGetRegionSearchReq();
        assertEquals(29966, handler.getClass().getAnnotation(Opcodes.class).value());
        handler.handle(session, header, new byte[0]);
        assertEquals(1, sent.size());
        assertEquals(28985, sent.get(0).getOpcode());
        var fields = UnknownFieldSet.parseFrom(sent.get(0).getData());
        assertEquals(Set.of(5), fields.asMap().keySet());
        assertEquals(List.of(10047L), fields.getField(5).getVarintList());
    }
}
