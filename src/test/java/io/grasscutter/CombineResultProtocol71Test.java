package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;

import emu.grasscutter.net.proto.CombineDataNotifyOuterClass.CombineDataNotify;
import emu.grasscutter.net.proto.CombineReqOuterClass.CombineReq;
import emu.grasscutter.net.proto.CombineRspOuterClass.CombineRsp;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketCombineDataNotify;
import emu.grasscutter.server.packet.send.PacketCombineRsp;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.*;

/** Native CombineRsp parser and receiver multiplication, independent of generated field names. */
class CombineResultProtocol71Test {
    @Test
    void nativeRecipeCatalogNotificationHasALiveOpcode() {
        // 7.1 Type 82833: native getter 0x152681b20 returns 28314.
        assertEquals(forVersion(28314, 24832), new PacketCombineDataNotify(List.of()).getOpcode());
    }

    @Test
    void nativeRecipeCatalogListUsesPackedIds() throws Exception {
        // 7.1 Reader 0x152681a50 accepts packed/unpacked uint32 on field 13.
        byte[] sample = {(byte) forVersion(0x6a, 0x5a), 4, (byte) 0xf9, 0x55, (byte) 0xfa, 0x55};
        var packet = new PacketCombineDataNotify(List.of(11001, 11002));
        assertArrayEquals(sample, packet.getData());
        assertEquals(
                List.of(11001, 11002), CombineDataNotify.parseFrom(sample).getCombineIdListList());
    }

    private PacketCombineRsp result(int units, int total) {
        return new PacketCombineRsp(
                CombineReq.newBuilder()
                        .setCombineId(11001)
                        .setCombineCount(units)
                        .setAvatarGuid(123)
                        .build(),
                List.of(ItemParam.newBuilder().setItemId(112002).setCount(units * 3).build()),
                List.of(ItemParam.newBuilder().setItemId(112003).setCount(total).build()),
                List.of(),
                List.of(),
                List.of());
    }

    private Map<Integer, List<ItemParam>> items(byte[] bytes) throws Exception {
        var input = CodedInputStream.newInstance(bytes);
        var items = new HashMap<Integer, List<ItemParam>>();
        while (!input.isAtEnd()) {
            int tag = input.readTag();
            if ((tag & 7) == 2)
                items.computeIfAbsent(tag >>> 3, k -> new ArrayList<>())
                        .add(ItemParam.parseFrom(input.readByteArray()));
            else input.skipField(tag);
        }
        return items;
    }

    @Test
    void requestScalarsKeepVerifiedNativeTags() throws Exception {
        var request = CombineReq.parseFrom(fixture("0864382a7803", "202a30033864"));
        assertEquals(100, request.getCombineId());
        assertEquals(42, request.getAvatarGuid());
        assertEquals(3, request.getCombineCount());
    }

    @Test
    void responseScalarsKeepVerifiedNativeTags() throws Exception {
        var data = result(3, 6).getData();
        var input = CodedInputStream.newInstance(data);
        var fields = new HashMap<Integer, Long>();
        while (!input.isAtEnd()) {
            int tag = input.readTag();
            if ((tag & 7) == 0) fields.put(tag >>> 3, input.readUInt64());
            else input.skipField(tag);
        }
        assertEquals(11001L, fields.get(forVersion(14, 8)));
        assertEquals(3L, fields.get(forVersion(15, 14)));
        assertEquals(123L, fields.get(forVersion(4, 1)));
    }

    @Test
    void primaryItemsUseNativeResultField() throws Exception {
        var fields = items(result(1, 2).getData());
        assertTrue(fields.containsKey(forVersion(7, 6)));
        assertEquals(112003, fields.get(forVersion(7, 6)).get(0).getItemId());
        assertTrue(fields.keySet().stream().allMatch(f -> f < 50000));
    }

    @Test
    void nativePerUnitMultiplicationMatchesActualTotal() throws Exception {
        var fields = items(result(3, 6).getData());
        assertEquals(
                2,
                fields.getOrDefault(forVersion(7, 6), List.of(ItemParam.getDefaultInstance())).get(0).getCount());
        assertEquals(6, fields.get(forVersion(7, 6)).get(0).getCount() * 3);
    }

    @Test
    void unevenTotalUsesNativeAbsolutePrimaryList() throws Exception {
        var fields = items(result(3, 5).getData());
        assertEquals(
                5,
                fields.getOrDefault(forVersion(6, 3), List.of(ItemParam.getDefaultInstance())).get(0).getCount());
        assertFalse(fields.containsKey(forVersion(7, 6)));
    }

    @Test
    void consumedItemsKeepActualTotalOnCostField() throws Exception {
        var fields = items(result(3, 6).getData());
        assertEquals(112002, fields.get(forVersion(12, 9)).get(0).getItemId());
        assertEquals(9, fields.get(forVersion(12, 9)).get(0).getCount());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5})
    void everyRecoveredListExistsAtItsNativeTag(int index) {
        int tag = (V72 ? new int[] {3, 5, 6, 9, 11, 12} : new int[] {5, 6, 7, 9, 11, 12})[index];
        var descriptor = CombineRsp.getDescriptor();
        var field = descriptor.findFieldByNumber(tag);
        assertNotNull(field);
        assertTrue(field.isRepeated());
        assertEquals(Descriptors.FieldDescriptor.JavaType.MESSAGE, field.getJavaType());
        assertEquals(ItemParam.getDescriptor().getFullName(), field.getMessageType().getFullName());
    }

    @Test
    void responseDescriptorContainsNoSyntheticTags() {
        assertTrue(
                CombineRsp.getDescriptor().getFields().stream()
                        .allMatch(f -> f.getNumber() < 50000));
    }

    @Test
    void errorPacketUsesRetcodeFieldTwoAndNoItems() throws Exception {
        var bytes = new PacketCombineRsp(Retcode.RET_FAIL_VALUE).getData();
        assertEquals(2, CodedInputStream.newInstance(bytes).readTag() >>> 3);
        assertTrue(items(bytes).isEmpty());
        assertNotEquals(0, CombineRsp.parseFrom(bytes).getRetcode());
    }
}
