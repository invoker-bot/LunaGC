package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedInputStream;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import emu.grasscutter.net.proto.GetActivityInfoReqOuterClass.GetActivityInfoReq;
import emu.grasscutter.server.packet.recv.HandlerGetActivityInfoReq;
import emu.grasscutter.server.packet.send.PacketActivityInfoNotify;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Independent 7.1 client fixtures and 7.2 reference bytes. */
class ActivityDisplayProtocolTest {
    private static final boolean CLIENT_72 = BuildConfig.VERSION.equals("7.2.0");

    @Test
    void activityModuleRequestUsesTheSelectedOpcodeAndPackedList() throws Exception {
        // The 7.1 native codec at 0x149ee49e0 uses tag 0x72. Both fixtures ask for 5001 and 5003.
        var bytes = HexFormat.of().parseHex(CLIENT_72 ? "2a0489278b27" : "720489278b27");
        var request = GetActivityInfoReq.parseFrom(bytes);
        assertEquals(List.of(5001, 5003), request.getActivityIdListList());
        assertEquals(CLIENT_72 ? 22947 : 186, PacketOpcodes.GetActivityInfoReq);
        assertEquals(CLIENT_72 ? 22947 : 186, HandlerGetActivityInfoReq.class.getAnnotation(Opcodes.class).value());
        assertEquals(UnknownFieldSet.getDefaultInstance(), request.getUnknownFields());
        assertArrayEquals(bytes, request.toByteArray());
    }

    @Test
    void metConditionsAreReadableInBothPackedAndUnpackedForm() throws Exception {
        var info =
                ActivityInfo.newBuilder()
                        .setActivityId(5001)
                        .setActivityType(2)
                        .setScheduleId(5001005)
                        .addMeetCondList(500101)
                        .addMeetCondList(500103)
                        .build();
        var packet = new PacketActivityInfoNotify(info);
        assertEquals(CLIENT_72 ? 3191 : 8184, packet.getOpcode());
        int infoTag = CLIENT_72 ? 13 : 6;
        int conditionTag = CLIENT_72 ? 3 : 1917;
        var outer = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(infoTag), outer.asMap().keySet());
        var wire = UnknownFieldSet.parseFrom(outer.getField(infoTag).getLengthDelimitedList().get(0));
        assertEquals(CLIENT_72 ? Set.of(1, 2, 3, 8) : Set.of(2, 3, 10, 1917), wire.asMap().keySet());
        assertEquals(List.of(5001L), wire.getField(CLIENT_72 ? 1 : 2).getVarintList());
        assertEquals(List.of(5001005L), wire.getField(CLIENT_72 ? 2 : 3).getVarintList());
        assertEquals(List.of(2L), wire.getField(CLIENT_72 ? 8 : 10).getVarintList());
        // The 7.1 native reader handles tags 0x3be8 and 0x3bea (unpacked and packed).
        var conditions =
                CodedInputStream.newInstance(
                        wire.getField(conditionTag).getLengthDelimitedList().get(0).toByteArray());
        assertEquals(500101, conditions.readUInt32());
        assertEquals(500103, conditions.readUInt32());
        assertTrue(conditions.isAtEnd());
        var unpacked = ActivityInfo.parseFrom(HexFormat.of().parseHex(
                CLIENT_72 ? "1885c31e1887c31e" : "e87785c31ee87787c31e"));
        assertEquals(List.of(500101, 500103), unpacked.getMeetCondListList());
        assertEquals(UnknownFieldSet.getDefaultInstance(), unpacked.getUnknownFields());
    }
}
