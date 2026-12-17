package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.UnknownFieldSet;

import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.server.packet.send.*;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

/** Independent placement fixtures for both client versions. */
class WidgetPlacementProtocolTest {
    @Test
    void bagResponseUsesTheCurrentCommand() {
        assertEquals(forVersion(21894, 5379), new PacketWidgetDoBagRsp(220026).getOpcode());
    }

    @Test
    void bagResponseIdentifiesTheMaterial() throws Exception {
        var fields = UnknownFieldSet.parseFrom(new PacketWidgetDoBagRsp(220026).getData());
        assertEquals(220026L, fields.getField(forVersion(13, 7)).getVarintList().stream().findFirst().orElse(-1L));
        assertFalse(fields.hasField(12));
    }

    @Test
    void createResponseUsesTheCurrentCommand() {
        assertEquals(forVersion(7173, 8019), new PacketUseWidgetCreateGadgetRsp(220026).getOpcode());
    }

    @Test
    void createResponseUsesNativeReturnAndMaterialFields() throws Exception {
        var packet = new PacketUseWidgetCreateGadgetRsp(601, 220026);
        var fields = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(601L, fields.getField(forVersion(5, 1)).getVarintList().stream().findFirst().orElse(-1L));
        assertEquals(220026L, fields.getField(forVersion(11, 2)).getVarintList().stream().findFirst().orElse(-1L));
        assertEquals(2, fields.asMap().size());
    }

    @Test
    void createRequestReadsTheNativeMaterialPositionAndRotation() throws Exception {
        var pos = VectorOuterClass.Vector.newBuilder().setX(2).setY(3).setZ(4).build();
        var rot = VectorOuterClass.Vector.newBuilder().setY(90).build();
        var bytes = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(bytes);
        wire.writeUInt32(forVersion(4, 15), 220026);
        wire.writeMessage(forVersion(14, 12), pos);
        wire.writeMessage(forVersion(15, 11), rot);
        wire.flush();
        var request =
                UseWidgetCreateGadgetReqOuterClass.UseWidgetCreateGadgetReq.parseFrom(
                        bytes.toByteArray());
        assertEquals(220026, request.getMaterialId());
        assertEquals(pos, request.getPos());
        assertEquals(rot, request.getRot());
        assertEquals(forVersion(20020, 361), PacketOpcodes.UseWidgetCreateGadgetReq);
    }

    @Test
    void bagCreatorRequestRetainsTheVerifiedNativeNesting() throws Exception {
        var creator = new ByteArrayOutputStream();
        var inner = CodedOutputStream.newInstance(creator);
        inner.writeEnum(forVersion(1, 3), 2);
        inner.writeUInt32(forVersion(13, 10), 42);
        inner.flush();
        var bytes = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(bytes);
        wire.writeUInt32(forVersion(2, 1), 220026);
        wire.writeByteArray(forVersion(1378, 1416), creator.toByteArray());
        wire.flush();
        var request = WidgetDoBagReqOuterClass.WidgetDoBagReq.parseFrom(bytes.toByteArray());
        assertEquals(220026, request.getMaterialId());
        assertTrue(request.hasWidgetCreatorInfo());
        assertEquals(2, request.getWidgetCreatorInfo().getOpTypeValue());
        assertEquals(42, request.getWidgetCreatorInfo().getEntityId());
    }
}
