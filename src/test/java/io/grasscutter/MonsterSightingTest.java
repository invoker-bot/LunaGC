package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.data.excels.monster.MonsterData;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.server.game.GameServerPacketHandler;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.utils.JsonUtils;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.junit.jupiter.api.*;

class MonsterSightingTest {
    private static final int SLIME = 20011001;
    private final List<BasePacket> sent = new ArrayList<>();
    private AbilityTestFixture fixture;
    private GameServerPacketHandler router;
    private GameSession session;

    @BeforeEach
    void attach() throws Exception {
        Assumptions.assumeTrue(ClientWire.V72);
        fixture = new AbilityTestFixture();
        fixture.player.setUid(10007);
        fixture.player.setSceneId(3);
        session = new GameSession(null) {
            @Override public void send(BasePacket packet) { sent.add(packet); }
        };
        session.setPlayer(fixture.player);
        session.setState(GameSession.SessionState.ACTIVE);
        fixture.player.setSceneLoadState(SceneLoadState.LOADED);
        router = new GameServerPacketHandler(PacketHandler.class);
    }

    @AfterEach
    void detach() {
        if (fixture != null) fixture.close();
    }

    private void spawnSlime() {
        var data = JsonUtils.decode("{\"id\":20011001,\"type\":\"MONSTER_ORDINARY\",\"equips\":[]}",
                MonsterData.class);
        var monster = new EntityMonster(fixture.scene, data, new Position(), new Position(), 2) {
            @Override public void initAbilities() {}
            @Override public void recalcStats() {}
        };
        monster.setId(1234);
        fixture.scene.getEntities().put(monster.getId(), monster);
    }

    private void report(int tag, int monsterId) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var write = CodedOutputStream.newInstance(bytes);
        write.writeUInt32(tag, monsterId);
        write.flush();
        dispatch(bytes.toByteArray());
    }

    private void dispatch(byte[] body) {
        sent.clear();
        var head = PacketHead.newBuilder().setClientSequenceId(93).build();
        router.handle(session, 1882, head.toByteArray(), body);
    }

    private void response(boolean success) throws Exception {
        assertFalse(sent.isEmpty());
        var packet = sent.get(sent.size() - 1);
        assertEquals(6075, packet.getOpcode());
        assertEquals(93, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        var fields = UnknownFieldSet.parseFrom(packet.getData());
        if (success) assertTrue(fields.asMap().isEmpty());
        else {
            assertEquals(Set.of(13), fields.asMap().keySet());
            assertNotEquals(0, fields.getField(13).getVarintList().get(0));
        }
    }

    @Test
    void actualBeachSightingIsAcknowledgedOnceWithoutCountingAKill() throws Exception {
        spawnSlime();
        report(1, SLIME);
        response(true);
        assertEquals(List.of(4537, 6075), sent.stream().map(BasePacket::getOpcode).toList());
        var delta = UnknownFieldSet.parseFrom(sent.get(0).getData());
        assertEquals(Set.of(11), delta.asMap().keySet());
        var packed = delta.getField(11).getLengthDelimitedList().get(0).newCodedInput();
        assertEquals(SLIME, packed.readUInt32());
        assertTrue(packed.isAtEnd());
        report(1, SLIME);
        response(true);
        assertEquals(1, sent.size());
        var all = new emu.grasscutter.server.packet.send.PacketAllSeenMonsterNotify(fixture.player);
        assertEquals(22409, all.getOpcode());
        var snapshot = UnknownFieldSet.parseFrom(all.getData());
        assertEquals(Set.of(5), snapshot.asMap().keySet());
        assertEquals(delta.getField(11), snapshot.getField(5));
        assertTrue(fixture.player.getCodex().animalSnapshot().isEmpty());
    }

    @Test
    void aLoadingSceneOrMissingSessionCannotRevealAMonster() throws Exception {
        spawnSlime();
        session.setState(GameSession.SessionState.WAITING_FOR_LOGIN);
        report(1, SLIME);
        assertTrue(sent.isEmpty());
        session.setState(GameSession.SessionState.ACTIVE);
        fixture.player.setSceneLoadState(SceneLoadState.LOADING);
        report(1, SLIME);
        response(false);
        assertTrue(fixture.player.getCodex().seenMonsterSnapshot().isEmpty());
    }

    @Test
    void unknownMonstersAndBadBodiesCannotCreateDiscoveries() throws Exception {
        report(1, SLIME);
        response(false);
        spawnSlime();
        for (int invalid : new int[] {0, -1, 1234, SLIME + 1}) {
            report(1, invalid);
            response(false);
            assertEquals(1, sent.size());
        }
        report(12, SLIME);
        response(false);
        dispatch(new byte[] {8, (byte) 128});
        response(false);
        assertTrue(fixture.player.getCodex().animalSnapshot().isEmpty());
    }
}
