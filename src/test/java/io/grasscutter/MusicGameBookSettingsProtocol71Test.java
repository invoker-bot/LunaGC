package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;

import emu.grasscutter.net.packet.PacketOpcodes;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.*;

/** Independent native writers: request 0x14ebec3d0, response 0x14b9da500/0x14b9da9c0. */
class MusicGameBookSettingsProtocol71Test {
    private static final String SETTINGS = forVersion("100118ac0220ffffffff0f40016001680170ffffffff0f", "08012001300138ac02500160ffffffff0f68ffffffff0f");

    private Message prototype(String name) throws Exception {
        return (Message)
                Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name)
                        .getMethod("getDefaultInstance")
                        .invoke(null);
    }

    private Message parse(String name, String bytes) throws Exception {
        return prototype(name).getParserForType().parseFrom(HexFormat.of().parseHex(bytes));
    }

    private Object value(Message message, int number) {
        var field = message.getDescriptorForType().findFieldByNumber(number);
        assertNotNull(field, "Native field " + number);
        return message.getField(field);
    }

    @ParameterizedTest
    @CsvSource({"MusicGameBookSaveSettingsReq,25611,29756", "MusicGameBookSaveSettingsRsp,7502,5760"})
    void packetNumbersComeFromTheTwoNativeLiteralGetters(String name, int v71, int v72) throws Exception {
        assertEquals(forVersion(v71, v72), PacketOpcodes.class.getField(name).getInt(null));
    }

    @ParameterizedTest
    @CsvSource({
        "MusicGameBookSaveSettingsReq,NKFEGNKDBBK,14,15,MESSAGE",
        "MusicGameBookSaveSettingsRsp,NKFEGNKDBBK,3,10,MESSAGE",
        "MusicGameBookSaveSettingsRsp,retcode,14,14,INT32"
    })
    void fieldsHaveTheNativeNumbersAndTypes(String name, String field, int v71, int v72, String kind)
            throws Exception {
        var descriptor = prototype(name).getDescriptorForType().findFieldByName(field);
        assertNotNull(descriptor);
        assertEquals(forVersion(v71, v72), descriptor.getNumber());
        assertEquals(Descriptors.FieldDescriptor.Type.valueOf(kind), descriptor.getType());
        assertFalse(descriptor.isRepeated());
        if (kind.equals("MESSAGE"))
            assertEquals("MusicGameBookSettings", descriptor.getMessageType().getName());
    }

    @Test
    void requestNestsEveryCurrentSettingWithUnsignedWords() throws Exception {
        var request = parse("MusicGameBookSaveSettingsReq", forVersion("7217", "7a17") + SETTINGS);
        var settings = (Message) value(request, forVersion(14, 15));
        assertEquals(true, value(settings, forVersion(2, 1)));
        assertEquals(300, value(settings, forVersion(3, 7)));
        assertEquals(-1, value(settings, forVersion(4, 12)));
        assertEquals(true, value(settings, forVersion(8, 4)));
        assertEquals(true, value(settings, forVersion(12, 6)));
        assertEquals(true, value(settings, forVersion(13, 10)));
        assertEquals(-1, value(settings, forVersion(14, 13)));
        assertTrue(request.getUnknownFields().asMap().isEmpty());
        assertArrayEquals(HexFormat.of().parseHex(forVersion("7217", "7a17") + SETTINGS), request.toByteArray());
    }

    @Test
    void responseHasItsOwnSettingsTagAndASignedError() throws Exception {
        var wire = forVersion("1a17", "5217") + SETTINGS + "70ffffffffffffffffff01";
        var response = parse("MusicGameBookSaveSettingsRsp", wire);
        assertEquals(-1, value(response, 14));
        assertEquals(-1, value((Message) value(response, forVersion(3, 10)), forVersion(14, 13)));
        assertTrue(response.getUnknownFields().asMap().isEmpty());
        assertArrayEquals(HexFormat.of().parseHex(wire), response.toByteArray());
    }

    @ParameterizedTest
    @CsvSource({"MusicGameBookSaveSettingsReq,1", "MusicGameBookSaveSettingsRsp,2"})
    void onlyNativeFieldsAreDeclaredAndFutureFieldsSurvive(String name, int count)
            throws Exception {
        var message = parse(name, "f80111");
        assertEquals(count, message.getDescriptorForType().getFields().size());
        assertEquals(List.of(17L), message.getUnknownFields().getField(31).getVarintList());
        assertArrayEquals(HexFormat.of().parseHex("f80111"), message.toByteArray());
    }

    @Test
    void missingAndExplicitEmptySettingsHaveDifferentPresence() throws Exception {
        var empty = parse("MusicGameBookSaveSettingsReq", "");
        var explicit = parse("MusicGameBookSaveSettingsReq", forVersion("7200", "7a00"));
        var field = explicit.getDescriptorForType().findFieldByNumber(forVersion(14, 15));
        assertFalse(empty.hasField(field));
        assertTrue(explicit.hasField(field));
    }
}
