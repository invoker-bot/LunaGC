package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ForgeQueueManipulateReqOuterClass.ForgeQueueManipulateReq;
import emu.grasscutter.net.proto.ForgeQueueManipulateRspOuterClass.ForgeQueueManipulateRsp;
import emu.grasscutter.net.proto.ForgeQueueManipulateTypeOuterClass.ForgeQueueManipulateType;
import emu.grasscutter.net.proto.ItemHintOuterClass.ItemHint;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeAllForgeOutputRspOuterClass.TakeAllForgeOutputRsp;
import emu.grasscutter.server.packet.send.PacketForgeQueueManipulateRsp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

/** Byte samples follow the current native parser, independent of generated descriptors. */
class ForgeResultProtocol71Test {
    @Test
    void takeAllFieldsUseTheCurrentNativeTags() {
        var fields = TakeAllForgeOutputRsp.getDescriptor();
        assertEquals(forVersion(2, 12), fields.findFieldByName("retcode").getNumber());
        assertEquals(forVersion(5, 8), fields.findFieldByName("return_item_list").getNumber());
        assertEquals(forVersion(7, 13), fields.findFieldByName("extra_output_item_list").getNumber());
        assertEquals(forVersion(9, 3), fields.findFieldByName("fail_retcode_list").getNumber());
        assertEquals(forVersion(12, 14), fields.findFieldByName("output_item_list").getNumber());
    }

    @Test
    void nativeTakeAllSampleDecodesAllListsAndFailureCodes() throws Exception {
        // 7.1 Independently constructed from reader 0x1527708d0; not a captured packet.
        byte[] sample = fixture(
                "10012a04080b10023a04081610034a020102620408211004",
                "60014204080b10026a04081610031a020102720408211004");
        var reply = TakeAllForgeOutputRsp.parseFrom(sample);
        assertEquals(1, reply.getRetcode());
        assertEquals(11, reply.getReturnItemList(0).getItemId());
        assertEquals(2, reply.getReturnItemList(0).getCount());
        assertEquals(22, reply.getExtraOutputItemList(0).getItemId());
        assertEquals(3, reply.getExtraOutputItemList(0).getCount());
        assertEquals(List.of(1, 2), reply.getFailRetcodeListList());
        assertEquals(33, reply.getOutputItemList(0).getItemId());
        assertEquals(4, reply.getOutputItemList(0).getCount());
    }

    private static GameItem item(int id, int count, long guid) throws Exception {
        var item = new GameItem();
        item.setItemId(id);
        item.setCount(count);
        var field = GameItem.class.getDeclaredField("guid");
        field.setAccessible(true);
        field.setLong(item, guid);
        return item;
    }

    @Test
    void outputItemsUseTheNativeTag() {
        assertEquals(
                forVersion(2, 15),
                ForgeQueueManipulateRsp.getDescriptor()
                        .findFieldByName("output_item_list")
                        .getNumber());
    }

    @Test
    void refundItemsUseTheNativeTag() {
        assertEquals(
                forVersion(11, 8),
                ForgeQueueManipulateRsp.getDescriptor()
                        .findFieldByName("return_item_list")
                        .getNumber());
    }

    @Test
    void nativeExtraTypeAndErrorTagsRemainValid() {
        var descriptor = ForgeQueueManipulateRsp.getDescriptor();
        assertEquals(3, descriptor.findFieldByName("extra_output_item_list").getNumber());
        assertEquals(forVersion(6, 9), descriptor.findFieldByName("retcode").getNumber());
        assertEquals(forVersion(9, 5), descriptor.findFieldByName("manipulate_type").getNumber());
    }

    @Test
    void independentNativeSampleDecodesAllItemLists() throws Exception {
        byte[] nativeSample = fixture(
                "1208080b10021801205b1a06080c1003205c5a06080d1004205d30014801",
                "7a08080b10021801205b1a06080c1003205c4206080d1004205d48012801");
        var result = ForgeQueueManipulateRsp.parseFrom(nativeSample);
        assertEquals(1, result.getOutputItemListCount());
        assertEquals(11, result.getOutputItemList(0).getItemId());
        assertEquals(2, result.getOutputItemList(0).getCount());
        assertEquals(91, result.getOutputItemList(0).getGuid());
        assertTrue(result.getOutputItemList(0).getIsNew());
        assertEquals(12, result.getExtraOutputItemList(0).getItemId());
        assertEquals(13, result.getReturnItemList(0).getItemId());
        assertEquals(1, result.getRetcode());
        assertEquals(1, result.getManipulateTypeValue());
    }

    @Test
    void packetPopulatesOutputRefundAndExtraWithItemHints() throws Exception {
        var packet =
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SUCC,
                        ForgeQueueManipulateType.ForgeQueueManipulateType_RECEIVE_OUTPUT,
                        List.of(item(11, 2, 91)),
                        List.of(item(13, 4, 93)),
                        List.of(item(12, 3, 92)));
        assertEquals(PacketOpcodes.ForgeQueueManipulateRsp, packet.getOpcode());
        var result = ForgeQueueManipulateRsp.parseFrom(packet.getData());
        assertEquals(11, result.getOutputItemList(0).getItemId());
        assertEquals(2, result.getOutputItemList(0).getCount());
        assertEquals(91, result.getOutputItemList(0).getGuid());
        assertEquals(13, result.getReturnItemList(0).getItemId());
        assertEquals(12, result.getExtraOutputItemList(0).getItemId());
    }

    @Test
    void populatedPacketUsesIndependentNativeBytes() throws Exception {
        var packet =
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SVR_ERROR,
                        ForgeQueueManipulateType.ForgeQueueManipulateType_STOP_FORGE,
                        List.of(item(11, 2, 91)),
                        List.of(item(13, 4, 93)),
                        List.of(item(12, 3, 92)));
        assertArrayEquals(
                fixture(
                        "1206080b1002205b1a06080c1003205c300148015a06080d1004205d",
                        "1a06080c1003205c28014206080d1004205d48017a06080b1002205b"),
                packet.getData());
    }

    @Test
    void sharedItemHintScalarTagsMatchCurrentReader() throws Exception {
        byte[] sample = {8, 11, 16, 2, 24, 1, 32, 91};
        var hint = ItemHint.parseFrom(sample);
        assertEquals(11, hint.getItemId());
        assertEquals(2, hint.getCount());
        assertTrue(hint.getIsNew());
        assertEquals(91, hint.getGuid());
        assertArrayEquals(sample, hint.toByteArray());
    }

    @Test
    void requestMatchesCurrentNativeWriter() throws Exception {
        assertArrayEquals(
                fixture("10017803", "60037801"),
                ForgeQueueManipulateReq.newBuilder()
                        .setManipulateTypeValue(1)
                        .setForgeQueueId(3)
                        .build()
                        .toByteArray());
        var request = ForgeQueueManipulateReq.parseFrom(fixture("78031001", "78016003"));
        assertEquals(3, request.getForgeQueueId());
        assertEquals(1, request.getManipulateTypeValue());
    }

    @Test
    void emptyFailureDoesNotAddItemLists() throws Exception {
        var packet =
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SVR_ERROR,
                        ForgeQueueManipulateType.ForgeQueueManipulateType_RECEIVE_OUTPUT,
                        List.of(),
                        List.of(),
                        List.of());
        assertArrayEquals(fixture("3001", "4801"), packet.getData());
    }

    @Test
    void repeatedOutputEntriesPreserveDistinctWeaponGuids() throws Exception {
        var packet =
                new PacketForgeQueueManipulateRsp(
                        Retcode.RET_SUCC,
                        ForgeQueueManipulateType.ForgeQueueManipulateType_RECEIVE_OUTPUT,
                        List.of(item(11, 1, 91), item(11, 1, 92)),
                        List.of(),
                        List.of());
        var result = ForgeQueueManipulateRsp.parseFrom(packet.getData());
        assertEquals(2, result.getOutputItemListCount());
        assertEquals(91, result.getOutputItemList(0).getGuid());
        assertEquals(92, result.getOutputItemList(1).getGuid());
    }

    @Test
    void unknownEnumErrorCanBeEncodedWithoutThrowing() throws Exception {
        var packet =
                assertDoesNotThrow(
                        () ->
                                new PacketForgeQueueManipulateRsp(
                                        Retcode.RET_SVR_ERROR,
                                        ForgeQueueManipulateType.UNRECOGNIZED,
                                        List.of(),
                                        List.of(),
                                        List.of()));
        var result = ForgeQueueManipulateRsp.parseFrom(packet.getData());
        assertEquals(1, result.getRetcode());
        assertEquals(-1, result.getManipulateTypeValue());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MAX_VALUE})
    void unsignedHintValuesRoundTripWithGuid(int value) throws Exception {
        var hint = ItemHint.newBuilder().setItemId(value).setCount(value).setGuid(-1L).build();
        var result = ItemHint.parseFrom(hint.toByteArray());
        assertEquals(value, result.getItemId());
        assertEquals(value, result.getCount());
        assertEquals(-1L, result.getGuid());
    }
}
