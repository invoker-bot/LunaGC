package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.Descriptors.FieldDescriptor;
import com.google.protobuf.Message;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.packet.PacketOpcodesUtils;
import java.util.*;

/** Check the fields actually serialized by the loopback server. Never log message values. */
final class ClientWireFields {
    private final Map<Integer, Optional<Message>> types = new HashMap<>();
    private final Map<String, Set<Integer>> fields = new TreeMap<>();
    private final Set<Integer> commands = new TreeSet<>();
    private final Set<String> unsupported = new TreeSet<>();

    void observe(int opcode, byte[] payload) {
        commands.add(opcode);
        if (payload.length == 0) return;
        var type = types.computeIfAbsent(opcode, ClientWireFields::defaultInstance);
        try {
            if (type.isPresent()) {
                record(type.get().getParserForType().parseFrom(payload));
            } else {
                recordUnknown(PacketOpcodesUtils.getOpcodeName(opcode), UnknownFieldSet.parseFrom(payload));
            }
        } catch (com.google.protobuf.InvalidProtocolBufferException malformed) {
            fail("Cannot decode loopback response " + opcode, malformed);
        }
    }

    private static Optional<Message> defaultInstance(int opcode) {
        var name = PacketOpcodesUtils.getOpcodeName(opcode);
        try {
            var type = Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name);
            return Optional.of((Message) type.getMethod("getDefaultInstance").invoke(null));
        } catch (ClassNotFoundException handWrittenResponse) {
            return Optional.empty();
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot inspect response " + opcode, failure);
        }
    }

    private void record(Message message) {
        var type = message.getDescriptorForType().getFullName();
        recordUnknown(type, message.getUnknownFields());
        for (var entry : message.getAllFields().entrySet()) {
            var field = entry.getKey();
            recordTag(type, field.getNumber());
            if (field.getJavaType() != FieldDescriptor.JavaType.MESSAGE) continue;
            if (field.isRepeated()) {
                for (var item : (List<?>) entry.getValue()) record((Message) item);
            } else {
                record((Message) entry.getValue());
            }
        }
    }

    private void recordUnknown(String type, UnknownFieldSet unknown) {
        for (int tag : unknown.asMap().keySet()) recordTag(type, tag);
    }

    private void recordTag(String type, int number) {
        fields.computeIfAbsent(type, ignored -> new TreeSet<>()).add(number);
        if (number >= 50000) unsupported.add(type + "." + number);
    }

    void verify() {
        System.out.println("KCP server commands " + commands);
        fields.forEach((type, tags) -> System.out.println("KCP fields " + type + " " + tags));
        assertTrue(unsupported.isEmpty(), () -> "Compatibility tags sent to 7.2: " + unsupported);
    }
}
