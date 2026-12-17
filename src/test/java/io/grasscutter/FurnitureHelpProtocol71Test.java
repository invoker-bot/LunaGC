package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.*;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureMakeDataOuterClass.FurnitureMakeData;
import emu.grasscutter.net.proto.FurnitureMakeSlotOuterClass.FurnitureMakeSlot;

import org.junit.jupiter.api.Test;

import java.util.*;

class FurnitureHelpProtocol71Test {
    Descriptor descriptor(String name) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name);
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type, "Missing native schema " + name);
        return (Descriptor) type.getMethod("getDescriptor").invoke(null);
    }

    DynamicMessage parse(String name, String bytes) throws Exception {
        return DynamicMessage.parseFrom(descriptor(name), HexFormat.of().parseHex(bytes));
    }

    Object field(Message message, int tag) {
        var f = message.getDescriptorForType().findFieldByNumber(tag);
        assertNotNull(f);
        return message.getField(f);
    }

    @Test
    void assistanceEntryUsesCurrentNativeTags() throws Exception {
        var d = descriptor("FurnitureMakeHelpData");
        assertEquals(2, d.getFields().size());
        assertNotNull(d.findFieldByNumber(forVersion(3, 5)));
        assertNotNull(d.findFieldByNumber(forVersion(9, 6)));
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(3, 5)).getType());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(9, 6)).getType());
    }

    @Test
    void assistanceEntryDecodesRawNativeScalarVector() throws Exception {
        var m = parse("FurnitureMakeHelpData", forVersion("18914e4802", "28914e3002"));
        assertEquals(10001, field(m, forVersion(3, 5)));
        assertEquals(2, field(m, forVersion(9, 6)));
        assertArrayEquals(HexFormat.of().parseHex(forVersion("18914e4802", "28914e3002")), m.toByteArray());
    }

    @Test
    void assistanceEntryPreservesUnknownFields() throws Exception {
        var m = parse("FurnitureMakeHelpData", forVersion("18914e4802980607", "28914e3002980607"));
        assertEquals(10001, field(m, forVersion(3, 5)));
        assertTrue(m.getUnknownFields().hasField(99));
    }

    @Test
    void assistanceEntryPreservesUnsignedBits() throws Exception {
        assertEquals(-1, field(parse("FurnitureMakeHelpData", forVersion("18ffffffff0f", "28ffffffff0f")), forVersion(3, 5)));
    }

    @Test
    void helpResponseUsesNativeListAndErrorTags() throws Exception {
        var d = descriptor("FurnitureMakeHelpRsp");
        assertEquals(2, d.getFields().size());
        var list = d.findFieldByNumber(forVersion(3, 13));
        assertNotNull(list);
        assertTrue(list.isRepeated());
        assertEquals(descriptor("FurnitureMakeHelpData"), list.getMessageType());
        assertEquals(FieldDescriptor.Type.INT32, d.findFieldByNumber(forVersion(4, 2)).getType());
    }

    @Test
    void helpResponseRetainsEntryOrderAndSignedErrors() throws Exception {
        var m = parse("FurnitureMakeHelpRsp", forVersion("1a0318914e1a05480218924e20ffffffffffffffffff01", "6a0328914e6a05300228924e10ffffffffffffffffff01"));
        var list = (List<?>) field(m, forVersion(3, 13));
        assertEquals(2, list.size());
        assertEquals(10001, field((Message) list.get(0), forVersion(3, 5)));
        assertEquals(10002, field((Message) list.get(1), forVersion(3, 5)));
        assertEquals(-1, field(m, forVersion(4, 2)));
    }

    @Test
    void helpNotificationUsesNativeDetailsAndSlots() throws Exception {
        var d = descriptor("FurnitureMakeBeHelpedNotify");
        assertEquals(2, d.getFields().size());
        assertEquals(
                descriptor("FurnitureMakeBeHelpedData"), d.findFieldByNumber(forVersion(8, 10)).getMessageType());
        assertEquals(descriptor("FurnitureMakeSlot"), d.findFieldByNumber(forVersion(12, 2)).getMessageType());
    }

    @Test
    void helpedProfileAndTimeKeepConfirmedCurrentTags() throws Exception {
        var d = descriptor("FurnitureMakeBeHelpedData");
        assertEquals(5, d.getFields().size());
        assertEquals(FieldDescriptor.Type.FIXED32, d.findFieldByName("time").getType());
        assertEquals(forVersion(4, 11), d.findFieldByName("time").getNumber());
        assertEquals(forVersion(5, 6), d.findFieldByName("player_name").getNumber());
        assertEquals(forVersion(6, 7), d.findFieldByName("uid").getNumber());
        assertEquals(forVersion(9, 2), d.findFieldByName("icon").getNumber());
        assertEquals(forVersion(13, 8), d.findFieldByName("profile_picture").getNumber());
    }

    @Test
    void helpNotificationDecodesProfileAndEmptySlot() throws Exception {
        var m = parse("FurnitureMakeBeHelpedNotify", forVersion("420b25010000002a014130914e6200", "1200520b32014138914e5d01000000"));
        var detail = (Message) field(m, forVersion(8, 10));
        assertEquals(1, field(detail, forVersion(4, 11)));
        assertEquals("A", field(detail, forVersion(5, 6)));
        assertEquals(10001, field(detail, forVersion(6, 7)));
        assertTrue(m.hasField(descriptor("FurnitureMakeBeHelpedNotify").findFieldByNumber(forVersion(12, 2))));
    }

    BasePacket response(int ret, List<?> entries) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.server.packet.send.PacketFurnitureMakeHelpRsp");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        var values = new ArrayList<>();
        if (entries != null)
            for (var entry : entries) values.add(typed("FurnitureMakeHelpData", (Message) entry));
        return (BasePacket)
                type.getConstructor(int.class, List.class)
                        .newInstance(ret, entries == null ? null : values);
    }

    Object typed(String name, Message value) throws Exception {
        var type = Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name);
        return type.getMethod("parseFrom", byte[].class).invoke(null, value.toByteArray());
    }

    @Test
    void successfulHelpResponseSerializesOnlyConfirmedEntries() throws Exception {
        var entry = parse("FurnitureMakeHelpData", forVersion("18914e4802", "28914e3002"));
        var packet = response(0, List.of(entry));
        assertEquals(forVersion(23475, 2044), packet.getOpcode());
        var m = DynamicMessage.parseFrom(descriptor("FurnitureMakeHelpRsp"), packet.getData());
        assertEquals(1, ((List<?>) field(m, forVersion(3, 13))).size());
        assertEquals(0, field(m, forVersion(4, 2)));
    }

    @Test
    void failedHelpResponseDoesNotInventHistory() throws Exception {
        var packet = response(9756, List.of(parse("FurnitureMakeHelpData", forVersion("18914e4802", "28914e3002"))));
        var m = DynamicMessage.parseFrom(descriptor("FurnitureMakeHelpRsp"), packet.getData());
        assertEquals(9756, field(m, forVersion(4, 2)));
        assertTrue(((List<?>) field(m, forVersion(3, 13))).isEmpty());
    }

    @Test
    void emptySuccessfulHelpResponseHasNoEntries() throws Exception {
        var packet = response(0, null);
        assertTrue(
                ((List<?>)
                                field(
                                        DynamicMessage.parseFrom(
                                                descriptor("FurnitureMakeHelpRsp"),
                                                packet.getData()),
                                        forVersion(3, 13)))
                        .isEmpty());
    }

    @Test
    void notificationPacketCarriesProfileAndUpdatedQueue() throws Exception {
        Class<?> type = null;
        try {
            type =
                    Class.forName(
                            "emu.grasscutter.server.packet.send.PacketFurnitureMakeBeHelpedNotify");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        var detail = parse("FurnitureMakeBeHelpedData", forVersion("25010000002a014130914e", "32014138914e5d01000000"));
        var slot =
                FurnitureMakeSlot.newBuilder()
                        .addFurnitureMakeDataList(
                                FurnitureMakeData.newBuilder()
                                        .setMakeId(38)
                                        .setIndex(2)
                                        .setAccelerateTime(14400))
                        .build();
        var packet =
                (BasePacket)
                        type.getConstructor(
                                        Class.forName(
                                                "emu.grasscutter.net.proto.FurnitureMakeBeHelpedDataOuterClass$FurnitureMakeBeHelpedData"),
                                        FurnitureMakeSlot.class)
                                .newInstance(typed("FurnitureMakeBeHelpedData", detail), slot);
        assertEquals(forVersion(9270, 9956), packet.getOpcode());
        var value =
                DynamicMessage.parseFrom(
                        descriptor("FurnitureMakeBeHelpedNotify"), packet.getData());
        assertEquals(detail, field(value, forVersion(8, 10)));
        assertArrayEquals(slot.toByteArray(), ((Message) field(value, forVersion(12, 2))).toByteArray());
    }

    @Test
    void nullNotificationDetailsCannotSendInvalidSuccess() throws Exception {
        Class<?> type = null;
        try {
            type =
                    Class.forName(
                            "emu.grasscutter.server.packet.send.PacketFurnitureMakeBeHelpedNotify");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        var ctor =
                type.getConstructor(
                        Class.forName(
                                "emu.grasscutter.net.proto.FurnitureMakeBeHelpedDataOuterClass$FurnitureMakeBeHelpedData"),
                        FurnitureMakeSlot.class);
        assertThrows(
                java.lang.reflect.InvocationTargetException.class,
                () -> ctor.newInstance(null, FurnitureMakeSlot.getDefaultInstance()));
    }

    @Test
    void opcodesRemainDistinctFromOtherFurnitureResponses() {
        var values =
                List.of(
                        PacketOpcodes.FurnitureMakeHelpRsp,
                        PacketOpcodes.FurnitureMakeBeHelpedNotify,
                        PacketOpcodes.FurnitureMakeRsp,
                        PacketOpcodes.FurnitureMakeStartRsp,
                        PacketOpcodes.TakeFurnitureMakeRsp,
                        PacketOpcodes.TakeFurnitureMakeAllRsp,
                        PacketOpcodes.FurnitureMakeStartBatchRsp);
        assertEquals(values.size(), new HashSet<>(values).size());
    }
}
