package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.*;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureMakeCancelRspOuterClass.FurnitureMakeCancelRsp;
import emu.grasscutter.net.proto.FurnitureMakeDataOuterClass.FurnitureMakeData;
import emu.grasscutter.net.proto.FurnitureMakeSlotOuterClass.FurnitureMakeSlot;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.*;

class FurnitureCancelProtocol71Test {
    byte[] bytes(String value) {
        return HexFormat.of().parseHex(value);
    }

    Descriptor request() throws Exception {
        Class<?> type = null;
        try {
            type =
                    Class.forName(
                            "emu.grasscutter.net.proto.FurnitureMakeCancelReqOuterClass$FurnitureMakeCancelReq");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type, "Native cancellation request schema is missing");
        return (Descriptor) type.getMethod("getDescriptor").invoke(null);
    }

    FurnitureMakeSlot slot() {
        return FurnitureMakeSlot.newBuilder()
                .addFurnitureMakeDataList(
                        FurnitureMakeData.newBuilder()
                                .setIndex(1)
                                .setMakeId(38)
                                .setBeginTime(1700000000)
                                .setDurTime(3600))
                .build();
    }

    byte[] responseVector(int ret, int make, FurnitureMakeSlot slot) throws Exception {
        var output = new ByteArrayOutputStream();
        var writer = CodedOutputStream.newInstance(output);
        if (ret != 0) writer.writeInt32(forVersion(3, 12), ret);
        if (slot != null) writer.writeMessage(forVersion(6, 2), slot);
        if (make != 0) writer.writeUInt32(15, make);
        writer.flush();
        return output.toByteArray();
    }

    BasePacket packet(int ret, int make, List<FurnitureMakeData> slots) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.server.packet.send.PacketFurnitureMakeCancelRsp");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type, "Native cancellation response packet is missing");
        return (BasePacket)
                type.getConstructor(int.class, int.class, List.class).newInstance(ret, make, slots);
    }

    @Test
    void requestUsesNativeIndexAndRecipeTags() throws Exception {
        var d = request();
        assertEquals(2, d.getFields().size());
        assertEquals(forVersion(4, 14), d.findFieldByName("index").getNumber());
        assertEquals(forVersion(11, 9), d.findFieldByName("make_id").getNumber());
        assertTrue(
                d.getFields().stream().allMatch(f -> f.getType() == FieldDescriptor.Type.UINT32));
    }

    @Test
    void requestDecodesNativeVector() throws Exception {
        var d = request();
        var parsed = DynamicMessage.parseFrom(d, bytes(forVersion("20035826", "48267003")));
        assertEquals(3, parsed.getField(d.findFieldByNumber(forVersion(4, 14))));
        assertEquals(38, parsed.getField(d.findFieldByNumber(forVersion(11, 9))));
        assertArrayEquals(bytes(forVersion("20035826", "48267003")), parsed.toByteArray());
    }

    @Test
    void zeroIndexDoesNotNeedAFakeNonzeroSlot() throws Exception {
        var d = request();
        var parsed = DynamicMessage.parseFrom(d, bytes(forVersion("5826", "4826")));
        assertEquals(0, parsed.getField(d.findFieldByNumber(forVersion(4, 14))));
        assertEquals(38, parsed.getField(d.findFieldByNumber(forVersion(11, 9))));
        assertArrayEquals(bytes(forVersion("5826", "4826")), parsed.toByteArray());
    }

    @Test
    void unsignedIndexBitsArePreserved() throws Exception {
        var d = request();
        var parsed = DynamicMessage.parseFrom(d, bytes(forVersion("20ffffffff0f", "70ffffffff0f")));
        assertEquals(-1, parsed.getField(d.findFieldByNumber(forVersion(4, 14))));
        assertArrayEquals(bytes(forVersion("20ffffffff0f", "70ffffffff0f")), parsed.toByteArray());
    }

    @Test
    void emptyRequestHasZeroScalars() throws Exception {
        var d = request();
        var parsed = DynamicMessage.parseFrom(d, new byte[0]);
        assertEquals(0, parsed.getField(d.findFieldByNumber(forVersion(4, 14))));
        assertEquals(0, parsed.getField(d.findFieldByNumber(forVersion(11, 9))));
    }

    @Test
    void responseUsesCurrentNativeTags() {
        var d = FurnitureMakeCancelRsp.getDescriptor();
        assertEquals(3, d.getFields().size());
        assertEquals(forVersion(3, 12), d.findFieldByName("retcode").getNumber());
        assertEquals(forVersion(6, 2), d.findFieldByName("furniture_make_slot").getNumber());
        assertEquals(15, d.findFieldByName("make_id").getNumber());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByName("make_id").getType());
    }

    @Test
    void responseDecodesNativeMakeIdVector() throws Exception {
        assertEquals(38, FurnitureMakeCancelRsp.parseFrom(bytes("7826")).getMakeId());
    }

    @Test
    void responseDecodesNativeErrorVector() throws Exception {
        assertEquals(1, FurnitureMakeCancelRsp.parseFrom(bytes(forVersion("1801", "6001"))).getRetcode());
    }

    @Test
    void responseDecodesTheRemainingQueue() throws Exception {
        var parsed = FurnitureMakeCancelRsp.parseFrom(responseVector(0, 38, slot()));
        assertEquals(38, parsed.getMakeId());
        assertEquals(slot(), parsed.getFurnitureMakeSlot());
    }

    @Test
    void responseSerializesNativeMakeIdVector() {
        assertArrayEquals(
                bytes("7826"),
                FurnitureMakeCancelRsp.newBuilder().setMakeId(38).build().toByteArray());
    }

    @Test
    void responseSerializesNativeErrorVector() {
        assertArrayEquals(
                bytes(forVersion("1801", "6001")),
                FurnitureMakeCancelRsp.newBuilder().setRetcode(1).build().toByteArray());
    }

    @Test
    void responseSerializesTheCurrentQueueVector() throws Exception {
        assertArrayEquals(
                responseVector(0, 38, slot()),
                FurnitureMakeCancelRsp.newBuilder()
                        .setMakeId(38)
                        .setFurnitureMakeSlot(slot())
                        .build()
                        .toByteArray());
    }

    @Test
    void requestAndResponseOpcodesMatchNativeGetters() {
        assertEquals(forVersion(8383, 6034), PacketOpcodes.FurnitureMakeCancelReq);
        assertEquals(forVersion(8571, 5970), PacketOpcodes.FurnitureMakeCancelRsp);
    }

    @Test
    void packetSuccessIncludesOnlyRemainingTasks() throws Exception {
        var packet = packet(0, 38, slot().getFurnitureMakeDataListList());
        assertEquals(forVersion(8571, 5970), packet.getOpcode());
        assertArrayEquals(responseVector(0, 38, slot()), packet.getData());
    }

    @Test
    void packetFailureEchoesRecipeWithoutSuccessfulSlots() throws Exception {
        var packet = packet(Retcode.RET_SVR_ERROR_VALUE, 38, slot().getFurnitureMakeDataListList());
        var parsed = FurnitureMakeCancelRsp.parseFrom(packet.getData());
        assertEquals(Retcode.RET_SVR_ERROR_VALUE, parsed.getRetcode());
        assertEquals(38, parsed.getMakeId());
        assertFalse(parsed.hasFurnitureMakeSlot());
    }

    @Test
    void emptyRemainingQueueIsExplicitOnSuccess() throws Exception {
        var packet = packet(0, 38, List.of());
        var parsed = FurnitureMakeCancelRsp.parseFrom(packet.getData());
        assertTrue(parsed.hasFurnitureMakeSlot());
        assertEquals(0, parsed.getFurnitureMakeSlot().getFurnitureMakeDataListCount());
    }

    @Test
    void failureWithNoQueueUsesNativeRetcode() throws Exception {
        var packet = packet(Retcode.RET_FURNITURE_MAKE_NO_MAKE_DATA_VALUE, 38, null);
        assertArrayEquals(
                responseVector(Retcode.RET_FURNITURE_MAKE_NO_MAKE_DATA_VALUE, 38, null),
                packet.getData());
    }
}
