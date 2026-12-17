package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.*;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.FurnitureMakeDataOuterClass.FurnitureMakeData;
import emu.grasscutter.net.proto.FurnitureMakeSlotOuterClass.FurnitureMakeSlot;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.*;

class FurnitureBatchStartProtocol71Test {
    byte[] bytes(String hex) {
        return HexFormat.of().parseHex(hex);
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

    DynamicMessage parse(String name, byte[] value) throws Exception {
        return DynamicMessage.parseFrom(descriptor(name), value);
    }

    Object field(Message value, int tag) {
        var field = value.getDescriptorForType().findFieldByNumber(tag);
        assertNotNull(field);
        return value.getField(field);
    }

    BasePacket packet(int ret, List<FurnitureMakeData> jobs) throws Exception {
        Class<?> type = null;
        try {
            type =
                    Class.forName(
                            "emu.grasscutter.server.packet.send.PacketFurnitureMakeStartBatchRsp");
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        return (BasePacket) type.getConstructor(int.class, List.class).newInstance(ret, jobs);
    }

    FurnitureMakeData job() {
        return FurnitureMakeData.newBuilder()
                .setIndex(2)
                .setMakeId(38)
                .setAvatarId(10000014)
                .setBeginTime(1700000000)
                .setDurTime(43200)
                .build();
    }

    byte[] responseVector(int ret, List<FurnitureMakeData> jobs) throws Exception {
        var buffer = new ByteArrayOutputStream();
        var writer = CodedOutputStream.newInstance(buffer);
        if (ret != 0) writer.writeInt32(forVersion(4, 7), ret);
        if (jobs != null)
            writer.writeMessage(
                    forVersion(15, 11), FurnitureMakeSlot.newBuilder().addAllFurnitureMakeDataList(jobs).build());
        writer.flush();
        return buffer.toByteArray();
    }

    @Test
    void requestHasOneRepeatedList() throws Exception {
        var d = descriptor("FurnitureMakeStartBatchReq");
        assertEquals(1, d.getFields().size());
        var f = d.findFieldByNumber(forVersion(12, 1));
        assertNotNull(f);
        assertTrue(f.isRepeated());
        assertEquals(descriptor("FurnitureMakeStartInfo"), f.getMessageType());
    }

    @Test
    void instructionSharesSingleStartSemanticsWithDifferentRecipeTag() throws Exception {
        var d = descriptor("FurnitureMakeStartInfo");
        assertEquals(2, d.getFields().size());
        assertEquals(forVersion(7, 15), d.findFieldByName("make_id").getNumber());
        assertEquals(forVersion(12, 2), d.findFieldByName("avatar_id").getNumber());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(7, 15)).getType());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(12, 2)).getType());
    }

    @Test
    void instructionMatchesTheNativeWriter() throws Exception {
        var value = parse("FurnitureMakeStartInfo", bytes(forVersion("3826600e", "100e7826")));
        assertEquals(38, field(value, forVersion(7, 15)));
        assertEquals(14, field(value, forVersion(12, 2)));
        assertArrayEquals(bytes(forVersion("3826600e", "100e7826")), value.toByteArray());
    }

    @Test
    void defaultAvatarDoesNotInventACharacter() throws Exception {
        assertEquals(0, field(parse("FurnitureMakeStartInfo", bytes(forVersion("3826", "7826"))), forVersion(12, 2)));
    }

    @Test
    void repeatedJobsKeepOrderAndDuplicateRecipes() throws Exception {
        var value = parse("FurnitureMakeStartBatchReq", bytes(forVersion("6202382662043827600e62023826", "0a0278260a04100e78270a027826")));
        var jobs = (List<?>) field(value, forVersion(12, 1));
        assertEquals(3, jobs.size());
        assertEquals(38, field((Message) jobs.get(0), forVersion(7, 15)));
        assertEquals(39, field((Message) jobs.get(1), forVersion(7, 15)));
        assertEquals(14, field((Message) jobs.get(1), forVersion(12, 2)));
        assertEquals(38, field((Message) jobs.get(2), forVersion(7, 15)));
        assertArrayEquals(bytes(forVersion("6202382662043827600e62023826", "0a0278260a04100e78270a027826")), value.toByteArray());
    }

    @Test
    void emptyListRemainsEmpty() throws Exception {
        assertTrue(
                ((List<?>) field(parse("FurnitureMakeStartBatchReq", new byte[0]), forVersion(12, 1))).isEmpty());
    }

    @Test
    void allDefaultInstructionIsPreservedForBusinessValidation() throws Exception {
        var value = parse("FurnitureMakeStartBatchReq", bytes(forVersion("6200", "0a00")));
        assertEquals(1, ((List<?>) field(value, forVersion(12, 1))).size());
        assertArrayEquals(bytes(forVersion("6200", "0a00")), value.toByteArray());
    }

    @Test
    void unsignedRecipeBitsRemainAvailableForBusinessValidation() throws Exception {
        var value = parse("FurnitureMakeStartInfo", bytes(forVersion("38ffffffff0f", "78ffffffff0f")));
        assertEquals(-1, field(value, forVersion(7, 15)));
        assertArrayEquals(bytes(forVersion("38ffffffff0f", "78ffffffff0f")), value.toByteArray());
    }

    @Test
    void truncatedInstructionIsRejected() throws Exception {
        var d = descriptor("FurnitureMakeStartBatchReq");
        assertThrows(
                InvalidProtocolBufferException.class,
                () -> DynamicMessage.parseFrom(d, bytes(forVersion("620338", "0a0378"))));
    }

    @Test
    void responseUsesNativeErrorAndQueueTags() throws Exception {
        var d = descriptor("FurnitureMakeStartBatchRsp");
        assertEquals(2, d.getFields().size());
        assertEquals(forVersion(4, 7), d.findFieldByName("retcode").getNumber());
        assertEquals(forVersion(15, 11), d.findFieldByName("furniture_make_slot").getNumber());
        assertEquals(FieldDescriptor.Type.INT32, d.findFieldByNumber(forVersion(4, 7)).getType());
    }

    @Test
    void responseDecodesNativeQueueEnvelope() throws Exception {
        var value = parse("FurnitureMakeStartBatchRsp", responseVector(0, List.of(job())));
        var queue = (Message) field(value, forVersion(15, 11));
        assertEquals(
                FurnitureMakeSlot.newBuilder()
                        .addFurnitureMakeDataList(job())
                        .build()
                        .toByteString(),
                queue.toByteString());
    }

    @Test
    void responseDecodesNativeError() throws Exception {
        assertEquals(1, field(parse("FurnitureMakeStartBatchRsp", bytes(forVersion("2001", "3801"))), forVersion(4, 7)));
    }

    @Test
    void opcodesMatchNativeGetters() throws Exception {
        assertEquals(forVersion(871, 24699), PacketOpcodes.class.getField("FurnitureMakeStartBatchReq").getInt(null));
        assertEquals(forVersion(9832, 27397), PacketOpcodes.class.getField("FurnitureMakeStartBatchRsp").getInt(null));
    }

    @Test
    void successPacketCarriesTheFullQueue() throws Exception {
        var p = packet(0, List.of(job()));
        assertEquals(forVersion(9832, 27397), p.getOpcode());
        assertArrayEquals(responseVector(0, List.of(job())), p.getData());
    }

    @Test
    void failurePacketCannotCarrySuccessfulState() throws Exception {
        var p = packet(1, List.of(job()));
        assertArrayEquals(bytes(forVersion("2001", "3801")), p.getData());
    }

    @Test
    void successfulEmptyQueueIsExplicit() throws Exception {
        assertArrayEquals(bytes(forVersion("7a00", "5a00")), packet(0, List.of()).getData());
    }
}
