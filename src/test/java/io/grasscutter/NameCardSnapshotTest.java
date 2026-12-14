package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.home.GameHome;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetAllUnlockNameCardRspOuterClass.GetAllUnlockNameCardRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.SetNameCardReqOuterClass.SetNameCardReq;
import emu.grasscutter.net.proto.SetNameCardRspOuterClass.SetNameCardRsp;
import emu.grasscutter.net.proto.UpdatePlayerShowNameCardListReqOuterClass.UpdatePlayerShowNameCardListReq;
import emu.grasscutter.net.proto.UpdatePlayerShowNameCardListRspOuterClass.UpdatePlayerShowNameCardListRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.*;
import java.util.*;
import org.junit.jupiter.api.*;

class NameCardSnapshotTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private static final class RecordingPlayer extends Player {
        final List<BasePacket> packets = new ArrayList<>();
        int saves;

        @Override public void save() { saves++; }
        @Override public void sendPacket(BasePacket packet) { packets.add(packet); }
        @Override public Optional<GameHome> tryGetHome() { return Optional.empty(); }
    }

    private RecordingPlayer player;
    private GameSession session;

    @BeforeEach
    void setup() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
        player = new RecordingPlayer();
        player.setUid(10001);
        player.getNameCardList().addAll(List.of(210005, 210001, 210003));
        session = new GameSession(null) {
            @Override public void send(BasePacket packet) { player.packets.add(packet); }
        };
        session.setPlayer(player);
        player.setSession(session);
    }

    private byte[] request(PacketHandler handler, byte[] body, int expected) throws Exception {
        player.packets.clear();
        var header = PacketHead.newBuilder().setClientSequenceId(7102).build().toByteArray();
        handler.handle(session, header, body);
        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(expected, packet.getOpcode());
        assertEquals(7102, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        return packet.getData();
    }

    @Test
    void listReplyKeepsOnlyPositiveOwnedCardsSortedWithoutEditingTheSave() throws Exception {
        player.getNameCardList().addAll(Arrays.asList(-1, 0, null));
        var raw = request(new HandlerGetAllUnlockNameCardReq(), new byte[0], V72 ? 3306 : 4400);
        assertEquals(List.of(210001, 210003, 210005), GetAllUnlockNameCardRsp.parseFrom(raw).getNameCardListList());
        assertEquals(Set.of(V72 ? 6 : 7), UnknownFieldSet.parseFrom(raw).asMap().keySet());
        assertEquals(6, player.getNameCardList().size());
        assertEquals(0, player.saves);
    }

    private SetNameCardRsp select(int card) throws Exception {
        return SetNameCardRsp.parseFrom(request(new HandlerSetNameCardReq(),
                SetNameCardReq.newBuilder().setNameCardId(card).build().toByteArray(), V72 ? 5735 : 20885));
    }

    @Test
    void aLockedSelectionReturnsTheCurrentCardAndChangesNothing() throws Exception {
        var rejected = select(210002);
        assertEquals(7014, rejected.getRetcode());
        assertEquals(210001, rejected.getNameCardId());
        assertEquals(210001, player.getNameCardId());
        assertEquals(0, player.saves);
    }

    @Test
    void selectingAnOwnedCardIsDurableAndIdempotent() throws Exception {
        for (int attempt = 0; attempt < 2; attempt++) {
            var selected = select(210003);
            assertEquals(0, selected.getRetcode());
            assertEquals(210003, selected.getNameCardId());
            assertEquals(210003, player.getNameCardId());
            assertEquals(210003, player.getProfile().getNameCard());
            assertEquals(1, player.saves);
        }
    }

    private UpdatePlayerShowNameCardListRsp show(Integer... cards) throws Exception {
        var raw = request(new HandlerUpdatePlayerShowNameCardListReq(),
                UpdatePlayerShowNameCardListReq.newBuilder().addAllShowNameCardIdList(Arrays.asList(cards))
                        .build().toByteArray(), V72 ? 21097 : 22615);
        return UpdatePlayerShowNameCardListRsp.parseFrom(raw);
    }

    @Test
    void aShowcaseUpdateIsAtomicKeepsDisplayOrderAndCanBeCleared() throws Exception {
        var expected = List.of(210005, 210001);
        assertEquals(expected, show(210005, 210001).getShowNameCardIdListList());
        assertEquals(expected, show(210005, 210001).getShowNameCardIdListList());
        assertEquals(1, player.saves);
        assertEquals(7014, show(210003, 210002).getRetcode());
        assertNotEquals(0, show(210003, 210003).getRetcode());
        assertNotEquals(0, show(0).getRetcode());
        assertEquals(expected, player.getShowNameCardList());
        assertEquals(1, player.saves);
        assertEquals(0, show().getRetcode());
        assertTrue(player.getShowNameCardList().isEmpty());
        assertEquals(2, player.saves);
    }

    @Test
    void truncatedRequestsReplyButNeverClearOrReplaceCards() throws Exception {
        player.setShowNameCardList(List.of(210005));
        var select = request(new HandlerSetNameCardReq(), new byte[] {88, -1}, V72 ? 5735 : 20885);
        var show = request(new HandlerUpdatePlayerShowNameCardListReq(),
                new byte[] {(byte) (V72 ? 122 : 74), 1, -1}, V72 ? 21097 : 22615);
        assertNotEquals(0, SetNameCardRsp.parseFrom(select).getRetcode());
        assertNotEquals(0, UpdatePlayerShowNameCardListRsp.parseFrom(show).getRetcode());
        var unknown = request(new HandlerUpdatePlayerShowNameCardListReq(),
                new byte[] {16, 1}, V72 ? 21097 : 22615);
        assertNotEquals(0, UpdatePlayerShowNameCardListRsp.parseFrom(unknown).getRetcode());
        assertEquals(210001, player.getNameCardId());
        assertEquals(List.of(210005), player.getShowNameCardList());
        assertEquals(0, player.saves);
    }

    @Test
    void repeatGrantsNotifyOnceAndKeepTheWireField() throws Exception {
        player.addNameCard(210004);
        player.addNameCard(210004);
        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(V72 ? 23430 : 3626, packet.getOpcode());
        assertEquals(List.of(210004L), UnknownFieldSet.parseFrom(packet.getData()).getField(8).getVarintList());
    }
}
