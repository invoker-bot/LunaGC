package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;
import com.google.protobuf.Descriptors.*;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.*;

class SkillCookProtocol71Test {
    Descriptor descriptor(String name) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name);
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type, "Missing native skill cooking schema " + name);
        return (Descriptor) type.getMethod("getDescriptor").invoke(null);
    }

    DynamicMessage parse(String name, String hex) throws Exception {
        return DynamicMessage.parseFrom(descriptor(name), HexFormat.of().parseHex(hex));
    }

    Object field(Message value, int tag) {
        var f = value.getDescriptorForType().findFieldByNumber(tag);
        assertNotNull(f);
        return value.getField(f);
    }

    @Test
    void quotaNotificationDistinguishesResetTimeAndWeeklyCount() throws Exception {
        var d = descriptor("AvatarEscoffierSkillCookDataNotify");
        assertEquals(2, d.getFields().size());
        assertEquals(forVersion(6, 8), d.findFieldByName("last_refresh_time").getNumber());
        assertEquals(forVersion(13, 5), d.findFieldByName("finished_weekly_cook_num").getNumber());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(6, 8)).getType());
        assertEquals(FieldDescriptor.Type.UINT32, d.findFieldByNumber(forVersion(13, 5)).getType());
    }

    @Test
    void quotaNotificationDecodesIndependentTimeAndCount() throws Exception {
        var value = parse("AvatarEscoffierSkillCookDataNotify", forVersion("3080e2cfaa06680a", "280a4080e2cfaa06"));
        assertEquals(1700000000, field(value, forVersion(6, 8)));
        assertEquals(10, field(value, forVersion(13, 5)));
        assertArrayEquals(HexFormat.of().parseHex(forVersion("3080e2cfaa06680a", "280a4080e2cfaa06")), value.toByteArray());
    }

    @Test
    void missingWeeklyCountDefaultsToZero() throws Exception {
        var value = parse("AvatarEscoffierSkillCookDataNotify", forVersion("3080e2cfaa06", "4080e2cfaa06"));
        assertEquals(0, field(value, forVersion(13, 5)));
        assertEquals(1700000000, field(value, forVersion(6, 8)));
    }

    @Test
    void quotaTimestampPreservesUnsignedBits() throws Exception {
        var value = parse("AvatarEscoffierSkillCookDataNotify", forVersion("30ffffffff0f6801", "280140ffffffff0f"));
        assertEquals(-1, field(value, forVersion(6, 8)));
        assertEquals(1, field(value, forVersion(13, 5)));
    }

    @Test
    void quotaNotificationPreservesUnknownFields() throws Exception {
        var value = parse("AvatarEscoffierSkillCookDataNotify", forVersion("6803980607", "2803980607"));
        assertTrue(value.getUnknownFields().hasField(99));
        assertEquals(3, field(value, forVersion(13, 5)));
    }

    @Test
    void resultContainsKnownItemsTimeCountAndErrorFields() throws Exception {
        var d = descriptor("AvatarEscoffierSkillCookRsp");
        assertEquals(4, d.getFields().size());
        var items = d.findFieldByNumber(forVersion(4, 10));
        assertTrue(items.isRepeated());
        assertEquals(ItemParam.getDescriptor(), items.getMessageType());
        assertEquals(forVersion(5, 11), d.findFieldByName("finished_weekly_cook_num").getNumber());
        assertEquals(forVersion(13, 8), d.findFieldByName("last_refresh_time").getNumber());
        assertEquals(forVersion(12, 14), d.findFieldByName("retcode").getNumber());
        assertEquals(FieldDescriptor.Type.INT32, d.findFieldByNumber(forVersion(12, 14)).getType());
    }

    @Test
    void resultRawVectorRetainsTwoRewardsAndQuota() throws Exception {
        var output = new ByteArrayOutputStream();
        var writer = CodedOutputStream.newInstance(output);
        if (V72) writer.writeUInt32(8, 1700000000);
        writer.writeMessage(forVersion(4, 10), ItemParam.newBuilder().setItemId(108824).setCount(2).build());
        writer.writeMessage(forVersion(4, 10), ItemParam.newBuilder().setItemId(108822).setCount(1).build());
        writer.writeUInt32(forVersion(5, 11), 4);
        if (!V72) writer.writeUInt32(13, 1700000000);
        writer.flush();
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookRsp"), output.toByteArray());
        assertEquals(2, ((List<?>) field(value, forVersion(4, 10))).size());
        assertEquals(4, field(value, forVersion(5, 11)));
        assertEquals(1700000000, field(value, forVersion(13, 8)));
        assertEquals(0, field(value, forVersion(12, 14)));
        assertArrayEquals(output.toByteArray(), value.toByteArray());
    }

    @Test
    void negativeErrorsRetainSignedRepresentation() throws Exception {
        var value = parse("AvatarEscoffierSkillCookRsp", forVersion("60ffffffffffffffffff01", "70ffffffffffffffffff01"));
        assertEquals(-1, field(value, forVersion(12, 14)));
        assertTrue(((List<?>) field(value, forVersion(4, 10))).isEmpty());
    }

    @Test
    void resultPreservesForwardCompatibleFields() throws Exception {
        var value = parse("AvatarEscoffierSkillCookRsp", forVersion("2802980607", "5802980607"));
        assertTrue(value.getUnknownFields().hasField(99));
        assertEquals(2, field(value, forVersion(5, 11)));
    }

    BasePacket packet(String name, Class<?>[] parameters, Object... values) throws Exception {
        Class<?> type = null;
        try {
            type = Class.forName("emu.grasscutter.server.packet.send." + name);
        } catch (ClassNotFoundException old) {
        }
        assertNotNull(type);
        return (BasePacket) type.getConstructor(parameters).newInstance(values);
    }

    @Test
    void successfulResultCarriesConfirmedItemAndQuota() throws Exception {
        var packet =
                packet(
                        "PacketAvatarEscoffierSkillCookRsp",
                        new Class<?>[] {int.class, List.class, int.class, int.class},
                        0,
                        List.of(ItemParam.newBuilder().setItemId(108824).setCount(2).build()),
                        1700000000,
                        1);
        assertEquals(forVersion(1040, 2713), packet.getOpcode());
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookRsp"), packet.getData());
        assertEquals(1, ((List<?>) field(value, forVersion(4, 10))).size());
        assertEquals(1700000000, field(value, forVersion(13, 8)));
        assertEquals(1, field(value, forVersion(5, 11)));
        assertEquals(0, field(value, forVersion(12, 14)));
    }

    @Test
    void failedResultExcludesProductsButKeepsConfirmedQuota() throws Exception {
        var packet =
                packet(
                        "PacketAvatarEscoffierSkillCookRsp",
                        new Class<?>[] {int.class, List.class, int.class, int.class},
                        1,
                        List.of(ItemParam.newBuilder().setItemId(108824).setCount(2).build()),
                        1700000000,
                        10);
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookRsp"), packet.getData());
        assertTrue(((List<?>) field(value, forVersion(4, 10))).isEmpty());
        assertEquals(1, field(value, forVersion(12, 14)));
        assertEquals(10, field(value, forVersion(5, 11)));
        assertEquals(1700000000, field(value, forVersion(13, 8)));
    }

    @Test
    void zeroQuotaDoesNotInventFood() throws Exception {
        var packet =
                packet(
                        "PacketAvatarEscoffierSkillCookRsp",
                        new Class<?>[] {int.class, List.class, int.class, int.class},
                        0,
                        null,
                        1700000000,
                        0);
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookRsp"), packet.getData());
        assertTrue(((List<?>) field(value, forVersion(4, 10))).isEmpty());
        assertEquals(0, field(value, forVersion(5, 11)));
    }

    @Test
    void notificationPacketUsesCurrentOpcodeAndStateTags() throws Exception {
        var packet =
                packet(
                        "PacketAvatarEscoffierSkillCookDataNotify",
                        new Class<?>[] {int.class, int.class},
                        1700000000,
                        10);
        assertEquals(forVersion(7204, 9613), packet.getOpcode());
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookDataNotify"), packet.getData());
        assertEquals(1700000000, field(value, forVersion(6, 8)));
        assertEquals(10, field(value, forVersion(13, 5)));
    }

    @Test
    void notificationDoesNotReplaceZeroUsedCountWithTheLimit() throws Exception {
        var packet =
                packet(
                        "PacketAvatarEscoffierSkillCookDataNotify",
                        new Class<?>[] {int.class, int.class},
                        1700000000,
                        0);
        var value =
                DynamicMessage.parseFrom(
                        descriptor("AvatarEscoffierSkillCookDataNotify"), packet.getData());
        assertEquals(0, field(value, forVersion(13, 5)));
    }

    @Test
    void existingCookingAndSkillCookingResponsesDoNotCollide() {
        assertNotEquals(PacketOpcodes.PlayerCookRsp, PacketOpcodes.AvatarEscoffierSkillCookRsp);
        assertNotEquals(
                PacketOpcodes.AvatarEscoffierSkillCookDataNotify,
                PacketOpcodes.AvatarEscoffierSkillCookRsp);
    }
}
