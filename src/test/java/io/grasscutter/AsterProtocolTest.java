package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import emu.grasscutter.net.proto.AsterActivityDetailInfoOuterClass.AsterActivityDetailInfo;
import emu.grasscutter.net.proto.AsterLittleDetailInfoOuterClass.AsterLittleDetailInfo;
import emu.grasscutter.net.proto.AsterLittleInfoNotifyOuterClass.AsterLittleInfoNotify;
import emu.grasscutter.net.proto.AsterMiscInfoNotifyOuterClass.AsterMiscInfoNotify;
import emu.grasscutter.net.proto.SelectAsterMidDifficultyReqOuterClass.SelectAsterMidDifficultyReq;
import emu.grasscutter.net.proto.SelectAsterMidDifficultyRspOuterClass.SelectAsterMidDifficultyRsp;
import org.junit.jupiter.api.Test;

class AsterProtocolTest {
    private void assertLegacyRoute(int id, int opcode) {
        if (ClientWire.V72) assertTrue(opcode < 0, "Unconfirmed legacy routes must stay disabled");
        else assertEquals(id, opcode);
    }

    @Test
    void legacyDifficultyPairKeepsItsWireLayoutAndVersionBoundary() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(2, 42);
        out.writeUInt32(7, 2001009);
        out.writeUInt32(12, 5);
        out.flush();
        var request = SelectAsterMidDifficultyReq.parseFrom(bytes.toByteArray());
        assertEquals(42, request.getGadgetEntityId());
        assertEquals(2001009, request.getScheduleId());
        assertEquals(5, request.getDifficultyId());
        bytes.reset();
        out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(1, 42);
        out.writeUInt32(3, 2001009);
        out.writeInt32(12, -1);
        out.writeUInt32(15, 5);
        out.flush();
        var response = SelectAsterMidDifficultyRsp.parseFrom(bytes.toByteArray());
        assertEquals(42, response.getGadgetEntityId());
        assertEquals(2001009, response.getScheduleId());
        assertEquals(-1, response.getRetcode());
        assertEquals(5, response.getDifficultyId());
        assertLegacyRoute(29428, PacketOpcodes.SelectAsterMidDifficultyReq);
        assertLegacyRoute(2401, PacketOpcodes.SelectAsterMidDifficultyRsp);
    }

    @Test
    void legacyBalanceNotificationKeepsItsOpaqueScalars() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(13, 23);
        out.writeUInt32(15, 29);
        out.flush();
        var notification = AsterMiscInfoNotify.parseFrom(bytes.toByteArray());
        assertEquals(23, notification.getDKOEMPLNJBP());
        assertEquals(29, notification.getJAHBDIPMKMI());
        assertLegacyRoute(24878, PacketOpcodes.AsterMiscInfoNotify);
    }

    @Test
    void legacyLittleNotificationKeepsItsFieldAndVersionBoundary() throws Exception {
        var nested =
                AsterLittleDetailInfo.newBuilder().setBeginTime(123).setStageId(2).setIsOpen(true).build();
        var bytes = new java.io.ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeMessage(4, nested);
        out.flush();
        assertEquals(nested, AsterLittleInfoNotify.parseFrom(bytes.toByteArray()).getInfo());
        assertLegacyRoute(20608, PacketOpcodes.AsterLittleInfoNotify);
    }

    @Test
    void nativeDetailCurrencySlotsAndActivityOneofUseVerifiedWireTags() throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        out.writeUInt32(ClientWire.forVersion(1, 6), 13);
        out.writeUInt32(ClientWire.forVersion(5, 7), 17);
        out.flush();
        var detail = AsterActivityDetailInfo.parseFrom(bytes.toByteArray());
        var schema = AsterActivityDetailInfo.getDescriptor();
        assertEquals(13, detail.getField(schema.findFieldByNumber(ClientWire.forVersion(1, 6))));
        assertEquals(17, detail.getField(schema.findFieldByNumber(ClientWire.forVersion(5, 7))));
        bytes.reset();
        out = CodedOutputStream.newInstance(bytes);
        out.writeMessage(ClientWire.forVersion(1167, 1143), detail);
        out.flush();
        assertEquals(detail, ActivityInfo.parseFrom(bytes.toByteArray()).getAsterInfo());
    }
}
