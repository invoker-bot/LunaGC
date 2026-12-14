package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.MusicGameBookSettingsData;
import emu.grasscutter.net.proto.MusicGameBookAllDataNotifyOuterClass.MusicGameBookAllDataNotify;
import emu.grasscutter.net.proto.MusicGameBookRecordOuterClass.MusicGameBookRecord;
import emu.grasscutter.net.proto.MusicGameBookSaveModsReqOuterClass.MusicGameBookSaveModsReq;
import emu.grasscutter.net.proto.MusicGameBookSaveModsRspOuterClass.MusicGameBookSaveModsRsp;
import emu.grasscutter.net.proto.MusicGameBookSaveSettingsReqOuterClass.MusicGameBookSaveSettingsReq;
import emu.grasscutter.net.proto.MusicGameBookSaveSettingsRspOuterClass.MusicGameBookSaveSettingsRsp;
import emu.grasscutter.net.proto.MusicGameBookSettingsOuterClass.MusicGameBookSettings;
import emu.grasscutter.net.proto.UseItemReqOuterClass.UseItemReq;
import emu.grasscutter.net.proto.UseItemRspOuterClass.UseItemRsp;
import emu.grasscutter.server.packet.send.PacketMusicGameBookAllDataNotify;
import emu.grasscutter.server.packet.send.PacketMusicGameThemeUnlockNotify;
import java.util.*;
import org.junit.jupiter.api.*;

class MusicBookSnapshot72Test {
    @BeforeAll
    static void requireProfile() {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
    }

    @Test
    void unlockedThemesAndSelectedModsUseDifferentSetsFromBeatmapScores() throws Exception {
        var snapshot = new PacketMusicGameBookAllDataNotify(MusicGameBookAllDataNotify.newBuilder()
                .addDHDNMAMDHIP(8)
                .addJNJDOLEBBOO(9)
                .addPAEINCPKPHH(MusicGameBookRecord.newBuilder()
                        .setIHPMDKPGJLB(13).setMCPDKDGGBDD(56).setNFHCCJALOAJ(true).addJNJDOLEBBOO(5))
                .build());
        assertEquals(7274, snapshot.getOpcode());
        var wire = UnknownFieldSet.parseFrom(snapshot.getData());
        assertEquals(Set.of(7, 8, 9), wire.asMap().keySet());
        assertArrayEquals(new byte[] {8}, wire.getField(9).getLengthDelimitedList().get(0).toByteArray());
        assertArrayEquals(new byte[] {9}, wire.getField(8).getLengthDelimitedList().get(0).toByteArray());
        assertArrayEquals(new byte[] {16, 13, 26, 1, 5, 32, 1, 40, 56},
                wire.getField(7).getLengthDelimitedList().get(0).toByteArray());
        var unlock = new PacketMusicGameThemeUnlockNotify(8);
        assertEquals(2563, unlock.getOpcode());
        assertArrayEquals(new byte[] {48, 8}, unlock.getData());
    }

    @Test
    void allSevenNativeSettingsSurviveRequestPersistenceReplyAndLogin() throws Exception {
        assertEquals(29756, PacketOpcodes.MusicGameBookSaveSettingsReq);
        assertEquals(5760, PacketOpcodes.MusicGameBookSaveSettingsRsp);
        byte[] wire = {122, 14, 8, 1, 32, 1, 48, 1, 56, 17, 80, 1, 96, 18, 104, 19};
        var request = MusicGameBookSaveSettingsReq.parseFrom(wire);
        assertTrue(request.hasNKFEGNKDBBK());
        var settings = new MusicGameBookSettingsData(request.getNKFEGNKDBBK()).toProto();
        assertArrayEquals(Arrays.copyOfRange(wire, 2, wire.length), settings.toByteArray());
        for (int tag : List.of(1, 4, 6, 7, 10, 12, 13)) {
            byte[] single = {(byte) (tag * 8), 1};
            assertArrayEquals(single, new MusicGameBookSettingsData(
                    MusicGameBookSettings.parseFrom(single)).toProto().toByteArray());
        }
        var reply = MusicGameBookSaveSettingsRsp.newBuilder().setNKFEGNKDBBK(settings).build();
        wire[0] = 82;
        assertArrayEquals(wire, reply.toByteArray());
        var login = MusicGameBookAllDataNotify.newBuilder().setNKFEGNKDBBK(settings).build();
        wire[0] = 106;
        assertArrayEquals(wire, login.toByteArray());
    }

    @Test
    void inventoryEntryDecodesTheItemGuidSeparatelyFromTheTargetAndSelection() throws Exception {
        assertEquals(2122, PacketOpcodes.UseItemReq);
        assertEquals(24995, PacketOpcodes.UseItemRsp);
        var request = UseItemReq.parseFrom(new byte[] {10, 2, 3, 4, 16, 1, 32, 2, 48, 99, 72, 1, 120, 55});
        assertEquals(99L, request.getGuid());
        assertEquals(55L, request.getTargetGuid());
        assertEquals(1, request.getCount());
        assertTrue(request.getIsEnterMpDungeonTeam());
        assertEquals(2, request.getOptionIdx());
        assertEquals(List.of(3, 4), request.getOptionIdxListList());
        var reply = UseItemRsp.newBuilder().setGuid(99).setTargetGuid(55).setRetcode(2)
                .setOptionIdx(3).setItemId(101).addAllOptionIdxList(List.of(1, 2)).build();
        assertArrayEquals(new byte[] {10, 2, 1, 2, 16, 99, 24, 55, 32, 2, 40, 3, 48, 101},
                reply.toByteArray());
    }

    @Test
    void selectionHasItsOwnRequestAndResponseFields() throws Exception {
        assertEquals(7286, PacketOpcodes.MusicGameBookSaveModsReq);
        assertEquals(23352, PacketOpcodes.MusicGameBookSaveModsRsp);
        var selection = MusicGameBookSaveModsReq.parseFrom(new byte[] {50, 2, 2, 3});
        assertEquals(List.of(2, 3), selection.getJNJDOLEBBOOList());
        var reply = MusicGameBookSaveModsRsp.newBuilder()
                .addAllJNJDOLEBBOO(selection.getJNJDOLEBBOOList()).setRetcode(4).build();
        assertArrayEquals(new byte[] {104, 4, 122, 2, 2, 3}, reply.toByteArray());
    }
}
