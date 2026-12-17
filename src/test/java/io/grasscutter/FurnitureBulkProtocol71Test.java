package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.*;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureMakeDataOuterClass.FurnitureMakeData;
import emu.grasscutter.net.proto.FurnitureMakeSlotOuterClass.FurnitureMakeSlot;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.*;

class FurnitureBulkProtocol71Test {
    byte[] bytes(String value) {
        return HexFormat.of().parseHex(value);
    }

    Descriptor descriptor(String name) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name);
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type, "Missing native schema " + name);
        return (Descriptor) type.getMethod("getDescriptor").invoke(null);
    }

    DynamicMessage parse(String name, byte[] data) throws Exception {
        return DynamicMessage.parseFrom(descriptor(name), data);
    }

    Object field(Message value, int tag) {
        var descriptor = value.getDescriptorForType().findFieldByNumber(tag);
        assertNotNull(descriptor);
        return value.getField(descriptor);
    }

    ItemParam product() {
        return ItemParam.newBuilder().setItemId(360101).setCount(2).build();
    }

    FurnitureMakeSlot slot() {
        return FurnitureMakeSlot.newBuilder()
                .addFurnitureMakeDataList(
                        FurnitureMakeData.newBuilder()
                                .setIndex(2)
                                .setMakeId(38)
                                .setBeginTime(1700000000)
                                .setDurTime(3600))
                .build();
    }

    byte[] responseVector(int ret, List<ItemParam> products, FurnitureMakeSlot slot)
            throws Exception {
        var output = new ByteArrayOutputStream();
        var writer = CodedOutputStream.newInstance(output);
        if (!V72) for (var product : products) writer.writeMessage(8, product);
        if (ret != 0) writer.writeInt32(forVersion(9, 3), ret);
        if (slot != null) writer.writeMessage(forVersion(15, 7), slot);
        if (V72) for (var product : products) writer.writeMessage(13, product);
        writer.flush();
        return output.toByteArray();
    }

    BasePacket packet(int ret, List<ItemParam> products, List<FurnitureMakeData> slots)
            throws Exception {
        Class<?> type = null;
        try {
            type =
                    Class.forName(
                            "emu.grasscutter.server.packet.send.PacketTakeFurnitureMakeAllRsp");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        return (BasePacket)
                type.getConstructor(int.class, List.class, List.class)
                        .newInstance(ret, products, slots);
    }

    @Test
    void requestCarriesNativeRepeatedInstructions() throws Exception {
        var d = descriptor("TakeFurnitureMakeAllReq");
        assertEquals(1, d.getFields().size());
        var f = d.findFieldByNumber(forVersion(9, 13));
        assertNotNull(f);
        assertTrue(f.isRepeated());
        assertEquals(descriptor("FurnitureMakeTakeInfo"), f.getMessageType());
    }

    @Test
    void instructionUsesNativeIndexFastAndRecipeTags() throws Exception {
        var d = descriptor("FurnitureMakeTakeInfo");
        assertEquals(3, d.getFields().size());
        assertEquals(forVersion(2, 4), d.findFieldByName("index").getNumber());
        assertEquals(forVersion(4, 3), d.findFieldByName("is_fast_finish").getNumber());
        assertEquals(forVersion(10, 1), d.findFieldByName("make_id").getNumber());
        assertEquals(FieldDescriptor.Type.BOOL, d.findFieldByNumber(forVersion(4, 3)).getType());
    }

    @Test
    void instructionDecodesNormalAndFastValues() throws Exception {
        var value = parse("FurnitureMakeTakeInfo", bytes(forVersion("100320015026", "082618012003")));
        assertEquals(3, field(value, forVersion(2, 4)));
        assertEquals(true, field(value, forVersion(4, 3)));
        assertEquals(38, field(value, forVersion(10, 1)));
        assertArrayEquals(bytes(forVersion("100320015026", "082618012003")), value.toByteArray());
    }

    @Test
    void zeroIndexAndNormalFinishUseDefaults() throws Exception {
        var value = parse("FurnitureMakeTakeInfo", bytes(forVersion("5026", "0826")));
        assertEquals(0, field(value, forVersion(2, 4)));
        assertEquals(false, field(value, forVersion(4, 3)));
        assertEquals(38, field(value, forVersion(10, 1)));
    }

    @Test
    void instructionPreservesUnsignedIndexBits() throws Exception {
        var value = parse("FurnitureMakeTakeInfo", bytes(forVersion("10ffffffff0f", "20ffffffff0f")));
        assertEquals(-1, field(value, forVersion(2, 4)));
        assertArrayEquals(bytes(forVersion("10ffffffff0f", "20ffffffff0f")), value.toByteArray());
    }

    @Test
    void requestRetainsMixedInstructionsAndTheirOrder() throws Exception {
        var value = parse("TakeFurnitureMakeAllReq", bytes(forVersion("4a0250264a06100120015027", "6a0208266a06082718012001")));
        var instructions = (List<?>) field(value, forVersion(9, 13));
        assertEquals(2, instructions.size());
        assertEquals(false, field((Message) instructions.get(0), forVersion(4, 3)));
        assertEquals(true, field((Message) instructions.get(1), forVersion(4, 3)));
        assertEquals(39, field((Message) instructions.get(1), forVersion(10, 1)));
        assertArrayEquals(bytes(forVersion("4a0250264a06100120015027", "6a0208266a06082718012001")), value.toByteArray());
    }

    @Test
    void emptyRequestDoesNotInventInstructions() throws Exception {
        assertTrue(((List<?>) field(parse("TakeFurnitureMakeAllReq", new byte[0]), forVersion(9, 13))).isEmpty());
    }

    @Test
    void responseCarriesNativeRewardAndStateFields() throws Exception {
        var d = descriptor("TakeFurnitureMakeAllRsp");
        assertEquals(5, d.getFields().size());
        assertEquals(forVersion(8, 13), d.findFieldByName("output_item_list").getNumber());
        assertEquals(forVersion(9, 3), d.findFieldByName("retcode").getNumber());
        assertEquals(forVersion(15, 7), d.findFieldByName("furniture_make_slot").getNumber());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(14, 5)).getType());
        assertTrue(d.findFieldByNumber(forVersion(14, 5)).isPacked());
    }

    @Test
    void primaryRewardListIsDecodedFromNativeTag() throws Exception {
        var value = parse("TakeFurnitureMakeAllRsp", responseVector(0, List.of(product()), null));
        var list = (List<?>) field(value, forVersion(8, 13));
        assertEquals(1, list.size());
        assertEquals(360101, field((Message) list.get(0), 1));
        assertEquals(2, field((Message) list.get(0), 2));
    }

    @Test
    void markedSecondaryRewardsRemainSeparate() throws Exception {
        var output = new ByteArrayOutputStream();
        var writer = CodedOutputStream.newInstance(output);
        writer.writeMessage(forVersion(11, 10), product());
        writer.flush();
        var value = parse("TakeFurnitureMakeAllRsp", output.toByteArray());
        assertTrue(((List<?>) field(value, forVersion(8, 13))).isEmpty());
        assertEquals(1, ((List<?>) field(value, forVersion(11, 10))).size());
    }

    @Test
    void opaqueScalarListAcceptsNativePackedAndUnpackedForms() throws Exception {
        var packed = parse("TakeFurnitureMakeAllRsp", bytes(forVersion("72020003", "2a020003")));
        var unpacked = parse("TakeFurnitureMakeAllRsp", bytes(forVersion("70007003", "28002803")));
        assertEquals(List.of(0, 3), field(packed, forVersion(14, 5)));
        assertEquals(field(packed, forVersion(14, 5)), field(unpacked, forVersion(14, 5)));
        assertArrayEquals(bytes(forVersion("72020003", "2a020003")), unpacked.toByteArray());
    }

    @Test
    void failureUsesNativeInt32Tag() throws Exception {
        assertEquals(1, field(parse("TakeFurnitureMakeAllRsp", bytes(forVersion("4801", "1801"))), forVersion(9, 3)));
    }

    @Test
    void nativeRemainingQueueIsDecoded() throws Exception {
        var value = parse("TakeFurnitureMakeAllRsp", responseVector(0, List.of(), slot()));
        var remaining = (Message) field(value, forVersion(15, 7));
        assertEquals(slot().toByteString(), remaining.toByteString());
    }

    @Test
    void opcodeGettersMatchNativeTypes() {
        assertEquals(forVersion(478, 29927), PacketOpcodes.TakeFurnitureMakeAllReq);
        assertEquals(forVersion(27862, 23934), PacketOpcodes.TakeFurnitureMakeAllRsp);
    }

    @Test
    void successfulPacketContainsConfirmedRewardsAndRemainingQueue() throws Exception {
        var packet = packet(0, List.of(product()), slot().getFurnitureMakeDataListList());
        assertEquals(forVersion(27862, 23934), packet.getOpcode());
        assertArrayEquals(responseVector(0, List.of(product()), slot()), packet.getData());
    }

    @Test
    void failurePacketCannotLeakSuccessfulRewardsOrState() throws Exception {
        var packet = packet(1, List.of(product()), slot().getFurnitureMakeDataListList());
        var value = parse("TakeFurnitureMakeAllRsp", packet.getData());
        assertEquals(1, field(value, forVersion(9, 3)));
        assertTrue(((List<?>) field(value, forVersion(8, 13))).isEmpty());
        assertFalse(value.hasField(value.getDescriptorForType().findFieldByNumber(forVersion(15, 7))));
    }

    @Test
    void emptySuccessfulQueueIsExplicit() throws Exception {
        var value = parse("TakeFurnitureMakeAllRsp", packet(0, List.of(), List.of()).getData());
        assertTrue(value.hasField(value.getDescriptorForType().findFieldByNumber(forVersion(15, 7))));
    }
}
