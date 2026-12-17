package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SalesmanActivityDetailInfoOuterClass.SalesmanActivityDetailInfo;
import emu.grasscutter.net.proto.SalesmanTakeRewardReqOuterClass.SalesmanTakeRewardReq;
import emu.grasscutter.net.proto.SalesmanTakeRewardRspOuterClass.SalesmanTakeRewardRsp;
import emu.grasscutter.net.proto.SalesmanDeliverItemReqOuterClass.SalesmanDeliverItemReq;
import emu.grasscutter.net.proto.SalesmanDeliverItemRspOuterClass.SalesmanDeliverItemRsp;
import emu.grasscutter.server.packet.send.PacketSalesmanDeliverItemRsp;
import emu.grasscutter.server.packet.send.PacketSalesmanTakeRewardRsp;
import emu.grasscutter.net.proto.SalesmanStatusTypeOuterClass.SalesmanStatusType;
import java.io.ByteArrayOutputStream;
import java.util.*;
import org.junit.jupiter.api.Test;

class SalesmanProtocolTest {
    @Test void deliveryRequestAndResponseUseRecoveredNativeTags() throws Exception {
        assertEquals(forVersion(988, 9914), PacketOpcodes.SalesmanDeliverItemReq);
        assertEquals(forVersion(28807, 29329), PacketOpcodes.SalesmanDeliverItemRsp);
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(forVersion(15, 3), 5003009); out.flush();
        var request = SalesmanDeliverItemReq.parseFrom(bytes.toByteArray());
        assertEquals(5003009, request.getScheduleId()); assertArrayEquals(bytes.toByteArray(), request.toByteArray());
        bytes.reset(); out = CodedOutputStream.newInstance(bytes);
        if (V72) out.writeUInt32(2, 5003009);
        out.writeInt32(forVersion(12, 7), -1);
        if (!V72) out.writeUInt32(14, 5003009);
        out.flush();
        var response = SalesmanDeliverItemRsp.parseFrom(bytes.toByteArray());
        assertEquals(-1, response.getRetcode()); assertEquals(5003009, response.getScheduleId());
        assertArrayEquals(bytes.toByteArray(), response.toByteArray());
        var packet = new PacketSalesmanDeliverItemRsp(5003009, -1);
        assertEquals(forVersion(28807, 29329), packet.getOpcode()); assertArrayEquals(bytes.toByteArray(), packet.getData());
    }
    @Test void rewardRequestUsesNativeTagsAndPacketId() throws Exception {
        assertEquals(forVersion(21130, 23930), PacketOpcodes.SalesmanTakeRewardReq);
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(forVersion(9, 10), 5003009); out.writeUInt32(forVersion(13, 12), 3); out.flush();
        var request = SalesmanTakeRewardReq.parseFrom(bytes.toByteArray());
        assertEquals(5003009, request.getScheduleId()); assertEquals(3, request.getPosition());
        assertArrayEquals(bytes.toByteArray(), request.toByteArray());
    }
    @Test void rewardResponseRetcodeAndPositionAreNotTheOldThreeFiveTags() throws Exception {
        assertEquals(forVersion(29368, 28712), PacketOpcodes.SalesmanTakeRewardRsp);
        var bytes = new ByteArrayOutputStream(); var out = CodedOutputStream.newInstance(bytes);
        if (V72) {
            out.writeUInt32(1, 470001);
            out.writeUInt32(7, 5003009);
            out.writeUInt32(10, 3);
            out.writeInt32(11, -1);
        } else {
            out.writeUInt32(2, 5003009);
            out.writeUInt32(10, 470001);
            out.writeInt32(14, -1);
            out.writeUInt32(15, 3);
        }
        out.flush();
        var response = SalesmanTakeRewardRsp.parseFrom(bytes.toByteArray());
        assertEquals(5003009, response.getScheduleId()); assertEquals(470001, response.getRewardId());
        assertEquals(-1, response.getRetcode()); assertEquals(3, response.getPosition());
        assertArrayEquals(bytes.toByteArray(), response.toByteArray());
    }
    @Test void detailReplacesPlaceholderTagsWithoutInventingUnresolvedMeanings() throws Exception {
        var builder = SalesmanActivityDetailInfo.newBuilder().setDayIndex(7)
                .setStatus(SalesmanStatusType.SALESMAN_STATUS_DELIVERED)
                .setKOPLLPLDGGH(true).putSelectedRewardIdMap(3, 470001);
        var descriptor = SalesmanActivityDetailInfo.getDescriptor();
        var unsigned = V72 ? List.of(3, 8, 10, 12, 15) : List.of(1, 3, 6, 8, 9);
        for (int slot : unsigned) builder.setField(descriptor.findFieldByNumber(slot), slot);
        builder.setField(descriptor.findFieldByNumber(forVersion(7, 9)), true);
        var detail = builder.build();
        var wire=UnknownFieldSet.parseFrom(detail.toByteArray());
        assertEquals(V72 ? Set.of(1,2,3,8,9,10,11,12,13,15) : Set.of(1,3,4,6,7,8,9,10,12,15),wire.asMap().keySet());
        assertEquals(List.of(7L),wire.getField(forVersion(15, 11)).getVarintList());
        assertEquals(List.of(3L),wire.getField(forVersion(10, 2)).getVarintList());
        assertEquals(List.of(1L),wire.getField(forVersion(12, 1)).getVarintList());
        var entry=UnknownFieldSet.parseFrom(wire.getField(forVersion(4, 13)).getLengthDelimitedList().get(0));
        assertEquals(List.of(3L),entry.getField(1).getVarintList());
        assertEquals(List.of(470001L),entry.getField(2).getVarintList());
    }
    @Test void rewardPacketEchoesNativeScheduleAndPositionWithoutAdvertisingAFailedGrant() throws Exception {
        var packet = new PacketSalesmanTakeRewardRsp(5003010, 7, 470007, 0);
        assertEquals(forVersion(29368, 28712), packet.getOpcode());
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(forVersion(2, 7),forVersion(10, 1),forVersion(15, 10)), wire.asMap().keySet());
        assertEquals(List.of(5003010L), wire.getField(forVersion(2, 7)).getVarintList());
        assertEquals(List.of(470007L), wire.getField(forVersion(10, 1)).getVarintList());
        assertEquals(List.of(7L), wire.getField(forVersion(15, 10)).getVarintList());
        var failure = SalesmanTakeRewardRsp.parseFrom(new PacketSalesmanTakeRewardRsp(5003010, -1, 470007, -1).getData());
        assertEquals(-1, failure.getRetcode()); assertEquals(-1, failure.getPosition()); assertEquals(0, failure.getRewardId());
    }
}
