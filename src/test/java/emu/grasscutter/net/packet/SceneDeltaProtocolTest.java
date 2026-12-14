package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.net.proto.SelectWorktopOptionRspOuterClass.SelectWorktopOptionRsp;
import emu.grasscutter.net.proto.WorktopOptionNotifyOuterClass.WorktopOptionNotify;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import org.junit.jupiter.api.*;

class SceneDeltaProtocolTest {
    @BeforeEach
    void only72() {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
    }

    @Test
    void leavingAGroupSendsPackedIdsUnderTheNativeCommand() throws Exception {
        var packet = new PacketGroupUnloadNotify(List.of(100, 101));
        assertEquals(23385, packet.getOpcode());
        assertArrayEquals(new byte[] {58, 2, 100, 101}, packet.getData());
    }

    @Test
    void loginResinIncludesTheActualPurchaseCountAndNextRefresh() throws Exception {
        var player = new Player();
        player.setProperty(PlayerProperty.PROP_PLAYER_RESIN, 97, false);
        player.setResinBuyCount(3);
        player.setNextResinRefresh(1777000091);
        var packet = new PacketResinChangeNotify(player);
        assertEquals(24057, packet.getOpcode());
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(9, 11, 12), wire.asMap().keySet());
        assertEquals(List.of(1777000091L), wire.getField(9).getVarintList());
        assertEquals(List.of(97L), wire.getField(11).getVarintList());
        assertEquals(List.of(3L), wire.getField(12).getVarintList());
    }

    @Test
    void experienceChangeCarriesTheReasonAndBothValues() throws Exception {
        var property = PlayerProperty.PROP_PLAYER_EXP;
        var packet = new PacketPlayerPropChangeReasonNotify(new Player(), property, 17, 33,
                PropChangeReason.PropChangeReason_PROP_CHANGE_PLAYER_ADD_EXP);
        assertEquals(27727, packet.getOpcode());
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(1, 3, 8, 15), wire.asMap().keySet());
        assertEquals(List.of((long) property.getId()), wire.getField(8).getVarintList());
        assertEquals(List.of(10L), wire.getField(3).getVarintList());
        assertEquals(List.of(Float.floatToIntBits(17)), wire.getField(1).getFixed32List());
        assertEquals(List.of(Float.floatToIntBits(33)), wire.getField(15).getFixed32List());
    }

    @Test
    void selectingAnOfferedOptionUsesTheSameGadgetAcrossAllMessages() throws Exception {
        assertEquals(5287, PacketOpcodes.WorktopOptionNotify);
        var offered = WorktopOptionNotify.parseFrom(new byte[] {24, 51, 98, 1, 7});
        assertEquals(51, offered.getGadgetEntityId());
        assertEquals(List.of(7), offered.getOptionListList());
        assertEquals(23200, PacketOpcodes.SelectWorktopOptionReq);
        var request = SelectWorktopOptionReq.parseFrom(new byte[] {120, 51, 72, 7});
        assertEquals(51, request.getGadgetEntityId());
        assertEquals(7, request.getOptionId());
        var packet = new PacketSelectWorktopOptionRsp(51, 7);
        assertEquals(25915, packet.getOpcode());
        assertArrayEquals(new byte[] {16, 51, 120, 7}, packet.getData());
        assertEquals(13, SelectWorktopOptionRsp.RETCODE_FIELD_NUMBER);
    }
}
