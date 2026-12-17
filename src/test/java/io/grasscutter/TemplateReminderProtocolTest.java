package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.FieldDescriptor.Type;

import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ShowTemplateReminderNotifyOuterClass.ShowTemplateReminderNotify;
import emu.grasscutter.server.packet.send.PacketShowTemplateReminderNotify;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.util.*;

class TemplateReminderProtocolTest {
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void independentNativeWireFixturesKeepSignedAndUnsignedListsSeparate(boolean packed)
            throws Exception {
        var output = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(output);
        // 7.1 native 0x1519dce80 reads uint32 at tag 4, uint32[] at tag 1, int32[] at tag 12.
        wire.writeUInt32(forVersion(4, 5), 110);
        if (packed) {
            var numbers = new ByteArrayOutputStream();
            var values = CodedOutputStream.newInstance(numbers);
            values.writeInt32NoTag(0);
            values.writeInt32NoTag(-1);
            values.writeInt32NoTag(Integer.MIN_VALUE);
            values.writeInt32NoTag(Integer.MAX_VALUE);
            values.flush();
            wire.writeByteArray(forVersion(12, 14), numbers.toByteArray());
            wire.writeByteArray(
                    forVersion(1, 8), new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x0f});
        } else {
            for (int value : new int[] {0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE})
                wire.writeInt32(forVersion(12, 14), value);
            wire.writeUInt32(forVersion(1, 8), -1);
        }
        wire.flush();
        var message = ShowTemplateReminderNotify.parseFrom(output.toByteArray());
        assertEquals(110, message.getTemplateReminderId());
        assertEquals(
                List.of(0, -1, Integer.MIN_VALUE, Integer.MAX_VALUE), message.getParamListList());
        assertEquals(List.of(-1), message.getParamUidListList());
        assertEquals(UnknownFieldSet.getDefaultInstance(), message.getUnknownFields());
    }

    @Test
    void sceneReminderUsesTheVerifiedCommandAndNativeParameterTag() throws Exception {
        var packet = new PacketShowTemplateReminderNotify(110, new int[] {0, 0});
        assertEquals(forVersion(28686, 23631), PacketOpcodes.ShowTemplateReminderNotify);
        assertEquals(forVersion(28686, 23631), packet.getOpcode());
        var raw = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(forVersion(4, 5), forVersion(12, 14)), raw.asMap().keySet());
        assertEquals(List.of(110L), raw.getField(forVersion(4, 5)).getVarintList());
        assertEquals(
                List.of(ByteString.copyFrom(new byte[] {0, 0})),
                raw.getField(forVersion(12, 14)).getLengthDelimitedList());
    }

    @Test
    void descriptorUsesTheNativeSignedAndUnsignedCodecTypes() {
        var fields = ShowTemplateReminderNotify.getDescriptor();
        assertEquals(Type.UINT32, fields.findFieldByNumber(forVersion(1, 8)).getType());
        assertTrue(fields.findFieldByNumber(forVersion(1, 8)).isRepeated());
        assertEquals(Type.UINT32, fields.findFieldByNumber(forVersion(4, 5)).getType());
        assertFalse(fields.findFieldByNumber(forVersion(4, 5)).isRepeated());
        assertEquals(Type.INT32, fields.findFieldByNumber(forVersion(12, 14)).getType());
        assertTrue(fields.findFieldByNumber(forVersion(12, 14)).isRepeated());
    }
}
