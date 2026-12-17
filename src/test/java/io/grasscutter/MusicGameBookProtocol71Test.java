package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;

import emu.grasscutter.net.packet.PacketOpcodes;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Independent 7.1 and 7.2 wire specimens. Unrouted recommendation messages keep the legacy schema. */
class MusicGameBookProtocol71Test {
    private Descriptors.Descriptor schema(String name) {
        return assertDoesNotThrow(
                () ->
                        (Descriptors.Descriptor)
                                Class.forName(
                                                "emu.grasscutter.net.proto."
                                                        + name
                                                        + "OuterClass$"
                                                        + name)
                                        .getMethod("getDescriptor")
                                        .invoke(null),
                name);
    }

    @ParameterizedTest
    @CsvSource(
            textBlock =
                    """
        MusicGameBookAllDataNotify,LKAIFMEKBNG,1,HBBNCPLDNLI,2,UINT32,false
        MusicGameBookAllDataNotify,DHDNMAMDHIP,2,DHDNMAMDHIP,9,UINT32,true
        MusicGameBookAllDataNotify,PAEINCPKPHH,3,PAEINCPKPHH,7,MESSAGE,true
        MusicGameBookAllDataNotify,POIDELONALN,5,MJAMKLJADJP,12,BOOL,false
        MusicGameBookAllDataNotify,KKCGHOOLALK,7,FKNAGFJCHHP,3,UINT32,true
        MusicGameBookAllDataNotify,DGEAGAANHHO,9,PIGKFHGIOFG,15,UINT32,false
        MusicGameBookAllDataNotify,NKFEGNKDBBK,10,NKFEGNKDBBK,13,MESSAGE,false
        MusicGameBookAllDataNotify,JNJDOLEBBOO,12,JNJDOLEBBOO,8,UINT32,true
        MusicGameBookAllDataNotify,ONCKJAILFEB,13,IOOONKMODDO,4,UINT32,true
        MusicGameBookAllDataNotify,OMFHIFALODP,14,GNPNGJGAFKM,11,UINT32,true
        MusicGameBookAllDataNotify,IMNOPIKEOBA,15,IMNOPIKEOBA,1,UINT32,false
        MusicGameBookRecord,NFHCCJALOAJ,4,NFHCCJALOAJ,4,BOOL,false
        MusicGameBookRecord,JNJDOLEBBOO,5,JNJDOLEBBOO,3,UINT32,true
        MusicGameBookRecord,MCPDKDGGBDD,10,MCPDKDGGBDD,5,UINT32,false
        MusicGameBookRecord,IHPMDKPGJLB,11,IHPMDKPGJLB,2,UINT32,false
        MusicGameBookSettings,FPCNMIDOPLO,2,FPCNMIDOPLO,1,BOOL,false
        MusicGameBookSettings,DBGINECAKNF,3,DBGINECAKNF,7,UINT32,false
        MusicGameBookSettings,OFKMLIACIHC,4,OFKMLIACIHC,12,UINT32,false
        MusicGameBookSettings,DKOKBJOJGAP,8,DKOKBJOJGAP,4,BOOL,false
        MusicGameBookSettings,JPMNHOHBKCA,12,JPMNHOHBKCA,6,BOOL,false
        MusicGameBookSettings,JDPOJFFPMHN,13,JDPOJFFPMHN,10,BOOL,false
        MusicGameBookSettings,NHIEOPAEFLF,14,NHIEOPAEFLF,13,UINT32,false
        MusicGameBookSettleReq,EGDIMEINBJA,1,EBAHDMALONH,6,UINT32,false
        MusicGameBookSettleReq,CAEKFNKKEPG,2,CAEKFNKKEPG,2,UINT32,false
        MusicGameBookSettleReq,IHPMDKPGJLB,4,IHPMDKPGJLB,14,UINT32,false
        MusicGameBookSettleReq,DFPIEMBCGCN,6,DFPIEMBCGCN,4,FLOAT,false
        MusicGameBookSettleReq,PGDGFMNNIII,7,BDFCEIHONMG,10,UINT32,false
        MusicGameBookSettleReq,BCBDBEFONEF,9,BCBDBEFONEF,9,UINT64,false
        MusicGameBookSettleReq,FMBMLBAGIIO,10,FMBMLBAGIIO,1,UINT32,true
        MusicGameBookSettleReq,FNCOKHKCDDG,13,FNCOKHKCDDG,7,BOOL,false
        MusicGameBookSettleReq,MPALNOCPELN,14,LAENGCHLBPO,11,UINT32,false
        MusicGameBookSettleReq,MIENEOHDNBB,773,MIENEOHDNBB,733,FLOAT,false
        MusicGameBookSettleReq,DGBEKHBEHFN,896,DGBEKHBEHFN,27,BOOL,false
        MusicGameBookSettleReq,LKIMDBMGKEM,1028,LKIMDBMGKEM,1218,UINT32,false
        MusicGameBookSettleReq,KBBAMIPLHEJ,1071,KBBAMIPLHEJ,1468,UINT32,true
        MusicGameBookSettleReq,GHHABIPEHNN,1274,KGMPIFLANKH,1247,UINT32,false
        MusicGameBookSettleReq,NGMCGJBAJJC,1565,NGMCGJBAJJC,506,BOOL,false
        MusicGameBookSettleReq,KGAGGALLDPO,1909,LKMMKGGHEOO,1899,UINT32,false
        MusicGameBookSettleReq,FJDDGBILJCF,2001,FJDDGBILJCF,1290,UINT32,false
        MusicGameBookStartReq,IHPMDKPGJLB,1,IHPMDKPGJLB,13,UINT32,false
        MusicGameBookStartReq,EGKLPEIGACI,3,EGKLPEIGACI,15,BOOL,false
        MusicGameBookStartReq,BCBDBEFONEF,4,BCBDBEFONEF,2,UINT64,false
        MusicGameBookSettleRsp,BLFNCCLLGLB,1,BLFNCCLLGLB,2,ENUM,false
        MusicGameBookSettleRsp,retcode,2,retcode,9,INT32,false
        MusicGameBookSettleRsp,IHPMDKPGJLB,3,IHPMDKPGJLB,13,UINT32,false
        MusicGameBookSettleRsp,PHKLGIKKAMA,4,PHKLGIKKAMA,6,BOOL,false
        MusicGameBookSettleRsp,OFKFKNJHDIO,5,OFKFKNJHDIO,11,UINT32,true
        MusicGameBookSettleRsp,IMNOPIKEOBA,6,IMNOPIKEOBA,15,UINT32,false
        MusicGameBookSettleRsp,OKICCBNHOOL,11,OKICCBNHOOL,5,BOOL,false
        MusicGameBookSettleRsp,BCBDBEFONEF,12,BCBDBEFONEF,1,UINT64,false
        MusicGameBookSettleRsp,JIOFAJEECJC,13,JIOFAJEECJC,14,BOOL,false
        MusicGameBookStartRsp,IHPMDKPGJLB,2,IHPMDKPGJLB,2,UINT32,false
        MusicGameBookStartRsp,retcode,9,retcode,12,INT32,false
        MusicGameBookStartRsp,BCBDBEFONEF,13,BCBDBEFONEF,6,UINT64,false
        GetRecommendedMusicGameBookReq,KKHMCPGDPJH,4,KKHMCPGDPJH,4,BOOL,false
        GetRecommendedMusicGameBookReq,JBDNPAECJKC,7,JBDNPAECJKC,7,UINT32,false
        GetRecommendedMusicGameBookRsp,BMDMNFLCPLF,7,BMDMNFLCPLF,7,MESSAGE,true
        GetRecommendedMusicGameBookRsp,retcode,15,retcode,15,INT32,false
        MusicGameBookBriefInfo,GKFDMEALPDH,1,GKFDMEALPDH,1,UINT32,false
        MusicGameBookBriefInfo,BBMIBHCCIKL,2,BBMIBHCCIKL,2,UINT32,false
        MusicGameBookBriefInfo,BCBDBEFONEF,3,BCBDBEFONEF,3,UINT64,false
        MusicGameBookBriefInfo,BAEBFNBAMEH,4,BAEBFNBAMEH,4,MESSAGE,false
        MusicGameBookBriefInfo,NLLCAHFHGNA,5,NLLCAHFHGNA,5,UINT32,false
        MusicGameBookBriefInfo,MHPONLPAOIH,6,MHPONLPAOIH,6,BOOL,false
        MusicGameBookBriefInfo,PCLFKIGAMFA,7,PCLFKIGAMFA,7,UINT32,false
        MusicGameBookBriefInfo,GKIAEIHNBGJ,8,GKIAEIHNBGJ,8,BOOL,false
        MusicGameBookBriefInfo,JIOFAJEECJC,9,JIOFAJEECJC,9,BOOL,false
        MusicGameBookBriefInfo,ANGGGIPAMIL,10,ANGGGIPAMIL,10,UINT32,false
        MusicGameBookBriefInfo,OGDFFPNPADF,11,OGDFFPNPADF,11,UINT32,false
        MusicGameBookBriefInfo,MCPDKDGGBDD,12,MCPDKDGGBDD,12,UINT32,false
        MusicGameBookBriefInfo,FGBMHEJKKGJ,13,FGBMHEJKKGJ,13,UINT32,false
        MusicGameBookBriefInfo,MHLFAFLKCGH,14,MHLFAFLKCGH,14,STRING,false
        MusicGameBookBriefInfo,CPKEBGBACCC,15,CPKEBGBACCC,15,BOOL,false
        MusicGameBookBriefInfo,IMNOPIKEOBA,519,IMNOPIKEOBA,519,UINT32,false
        MusicGameBookBriefInfo,IIDNHMHOGJD,1038,IIDNHMHOGJD,1038,STRING,false
        MusicGameBookBriefInfo,OHNBIBJGEAD,1216,OHNBIBJGEAD,1216,UINT32,true
        MusicGameBookBriefInfo,IBKJHNJPBHD,1296,IBKJHNJPBHD,1296,UINT32,true
        MusicGameBookBriefInfo,JLAFKJJIKGP,1755,JLAFKJJIKGP,1755,STRING,false
        MusicGameBookBriefInfo,AONJOPALEAM,1886,AONJOPALEAM,1886,UINT32,false
        MusicGameBookSocial,PBHMOCOLOME,7,PBHMOCOLOME,7,UINT32,false
        MusicGameBookSocial,LHNNNBBIPGK,8,LHNNNBBIPGK,8,UINT32,false
        MusicGameBookSocial,APLJOBOPOPP,11,APLJOBOPOPP,11,UINT32,false
        MusicGameBookSocial,LINEPEAIJGE,14,LINEPEAIJGE,14,UINT32,false
        MusicGameBookSocial,FGNHFELMGGC,15,FGNHFELMGGC,15,UINT32,false
        """)
    void nativeFieldLayout(
            String name, String name71, int tag71, String name72, int tag72,
            String type, boolean repeated) {
        String field = forVersion(name71, name72);
        int number = forVersion(tag71, tag72);
        var descriptor = schema(name).findFieldByName(field);
        assertNotNull(descriptor, name + "." + field);
        assertEquals(number, descriptor.getNumber());
        assertEquals(Descriptors.FieldDescriptor.Type.valueOf(type), descriptor.getType());
        assertEquals(repeated, descriptor.isRepeated());
        if (repeated && descriptor.getType() == Descriptors.FieldDescriptor.Type.UINT32)
            assertTrue(descriptor.isPacked());
    }

    @ParameterizedTest
    @CsvSource(
            textBlock =
                    """
        MusicGameBookAllDataNotify,11
        MusicGameBookRecord,4
        MusicGameBookSettings,7
        MusicGameBookSettleReq,17
        MusicGameBookStartReq,3
        MusicGameBookSettleRsp,9
        MusicGameBookStartRsp,3
        GetRecommendedMusicGameBookReq,2
        GetRecommendedMusicGameBookRsp,2
        MusicGameBookBriefInfo,21
        MusicGameBookSocial,5
        """)
    void onlyNativeFieldsAreDeclaredAndFutureFieldsSurvive(String name, int count)
            throws Exception {
        var descriptor = schema(name);
        assertEquals(count, descriptor.getFields().size());
        assertTrue(descriptor.getFields().stream().noneMatch(f -> f.getNumber() >= 50000));
        var generated =
                (Message)
                        Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name)
                                .getMethod("getDefaultInstance")
                                .invoke(null);
        byte[] bytes = wire(out -> out.writeUInt32(4095, -1));
        var parsed = generated.getParserForType().parseFrom(bytes);
        assertEquals(
                List.of(4294967295L), parsed.getUnknownFields().getField(4095).getVarintList());
        assertArrayEquals(bytes, parsed.toByteArray());
    }

    @ParameterizedTest
    @CsvSource(
            textBlock =
                    """
        MusicGameBookAllDataNotify,8786,7274
        MusicGameBookStartReq,27235,21030
        MusicGameBookStartRsp,29833,24922
        MusicGameBookSettleReq,3829,9855
        MusicGameBookSettleRsp,24067,21579
        GetRecommendedMusicGameBookReq,8475,-1
        GetRecommendedMusicGameBookRsp,23303,-1
        """)
    void packetNumbersAreCurrentNativeLiterals(String name, int v71, int v72) throws Exception {
        int opcode = PacketOpcodes.class.getField(name).getInt(null);
        if (V72 && v72 < 0) assertTrue(opcode < 0, "Unknown recommendation command must stay disabled");
        else assertEquals(forVersion(v71, v72), opcode);
    }

    @FunctionalInterface
    interface Body {
        void write(CodedOutputStream out) throws Exception;
    }

    private byte[] wire(Body body) throws Exception {
        var bytes = new ByteArrayOutputStream();
        var out = CodedOutputStream.newInstance(bytes);
        body.write(out);
        out.flush();
        return bytes.toByteArray();
    }

    private Message parse(String name, byte[] bytes) throws Exception {
        schema(name);
        var generated =
                (Message)
                        Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name)
                                .getMethod("getDefaultInstance")
                                .invoke(null);
        return generated.getParserForType().parseFrom(bytes);
    }

    private Object value(Message message, int field) {
        var descriptor = message.getDescriptorForType().findFieldByNumber(field);
        assertNotNull(descriptor, "Native field " + field);
        return message.getField(descriptor);
    }

    @ParameterizedTest
    @CsvSource(
            textBlock =
                    """
        MusicGameBookAllDataNotify,2,9
        MusicGameBookAllDataNotify,7,3
        MusicGameBookAllDataNotify,12,8
        MusicGameBookAllDataNotify,13,4
        MusicGameBookAllDataNotify,14,11
        MusicGameBookRecord,5,3
        MusicGameBookSettleReq,10,1
        MusicGameBookSettleReq,1071,1468
        MusicGameBookSettleRsp,5,11
        MusicGameBookBriefInfo,1216,1216
        MusicGameBookBriefInfo,1296,1296
        """)
    void repeatedWordsAcceptBothWireForms(String name, int v71, int v72) throws Exception {
        int field = forVersion(v71, v72);
        var words =
                wire(
                        out -> {
                            out.writeUInt32NoTag(128);
                            out.writeUInt32NoTag(-1);
                        });
        var packed = parse(name, wire(out -> out.writeByteArray(field, words)));
        var unpacked =
                parse(
                        name,
                        wire(
                                out -> {
                                    out.writeUInt32(field, 128);
                                    out.writeUInt32(field, -1);
                                }));
        assertEquals(List.of(128, -1), value(packed, field));
        assertEquals(packed, unpacked);
        assertArrayEquals(packed.toByteArray(), unpacked.toByteArray());
        assertTrue(packed.getUnknownFields().asMap().isEmpty());
    }

    @Test
    void directoryContainsTypedRecordsAndSettings() throws Exception {
        var settings =
                wire(
                        out -> {
                            out.writeBool(forVersion(2, 1), true);
                            out.writeUInt32(forVersion(3, 7), 90);
                            out.writeUInt32(forVersion(4, 12), 120);
                            out.writeBool(forVersion(8, 4), true);
                            out.writeBool(forVersion(12, 6), true);
                            out.writeBool(forVersion(13, 10), true);
                            out.writeUInt32(forVersion(14, 13), 3);
                        });
        var record =
                wire(
                        out -> {
                            out.writeBool(4, true);
                            out.writeUInt32(forVersion(5, 3), 100);
                            out.writeUInt32(forVersion(5, 3), 101);
                            out.writeUInt32(forVersion(10, 5), 123456);
                            out.writeUInt32(forVersion(11, 2), 400);
                        });
        var directory =
                parse(
                        "MusicGameBookAllDataNotify",
                        wire(
                                out -> {
                                    out.writeUInt32(forVersion(1, 2), 11);
                                    out.writeUInt32(forVersion(2, 9), 22);
                                    out.writeByteArray(forVersion(3, 7), record);
                                    out.writeByteArray(forVersion(3, 7), record);
                                    out.writeBool(forVersion(5, 12), true);
                                    out.writeUInt32(forVersion(7, 3), 77);
                                    out.writeUInt32(forVersion(9, 15), 99);
                                    out.writeByteArray(forVersion(10, 13), settings);
                                    out.writeUInt32(forVersion(12, 8), 12);
                                    out.writeUInt32(forVersion(13, 4), 13);
                                    out.writeUInt32(forVersion(14, 11), 14);
                                    out.writeUInt32(forVersion(15, 1), 15);
                                }));
        assertEquals(2, ((List<?>) value(directory, forVersion(3, 7))).size());
        var nested = (Message) ((List<?>) value(directory, forVersion(3, 7))).get(0);
        assertEquals(schema("MusicGameBookRecord"), nested.getDescriptorForType());
        assertEquals(400, value(nested, forVersion(11, 2)));
        assertEquals(123456, value(nested, forVersion(10, 5)));
        assertEquals(List.of(100, 101), value(nested, forVersion(5, 3)));
        var options = (Message) value(directory, forVersion(10, 13));
        assertEquals(schema("MusicGameBookSettings"), options.getDescriptorForType());
        assertEquals(true, value(options, forVersion(2, 1)));
        assertEquals(90, value(options, forVersion(3, 7)));
        assertEquals(3, value(options, forVersion(14, 13)));
        assertTrue(directory.getUnknownFields().asMap().isEmpty());
        assertTrue(nested.getUnknownFields().asMap().isEmpty());
        assertTrue(options.getUnknownFields().asMap().isEmpty());
    }

    @Test
    void startMessagesKeepFullWidthShareIdsAndIndependentFieldNumbers() throws Exception {
        var req =
                parse(
                        "MusicGameBookStartReq",
                        fixture("08ac02180120ffffffffffffffffff01", "68ac02780110ffffffffffffffffff01"));
        assertEquals(300, value(req, forVersion(1, 13)));
        assertEquals(true, value(req, forVersion(3, 15)));
        assertEquals(-1L, value(req, forVersion(4, 2)));
        assertEquals(3, req.getAllFields().size());
        var rsp =
                parse(
                        "MusicGameBookStartRsp",
                        wire(
                                out -> {
                                    out.writeUInt32(2, 300);
                                    out.writeInt32(forVersion(9, 12), -1);
                                    out.writeUInt64(forVersion(13, 6), -1L);
                                }));
        assertEquals(300, value(rsp, 2));
        assertEquals(-1, value(rsp, forVersion(9, 12)));
        assertEquals(-1L, value(rsp, forVersion(13, 6)));
        assertTrue(rsp.getUnknownFields().asMap().isEmpty());
        assertNotEquals(schema("MusicGameStartReq"), req.getDescriptorForType());
    }

    @Test
    void settleKeepsTwoDistinctFloatSlotsAndAllHighTags() throws Exception {
        var request =
                parse(
                        "MusicGameBookSettleReq",
                        wire(
                                out -> {
                                    out.writeUInt32(forVersion(1, 6), 11);
                                    out.writeUInt32(2, 22);
                                    out.writeUInt32(forVersion(4, 14), 44);
                                    out.writeFloat(forVersion(6, 4), 1.25f);
                                    out.writeUInt32(forVersion(7, 10), 77);
                                    out.writeUInt64(9, -1L);
                                    out.writeUInt32(forVersion(10, 1), 100);
                                    out.writeBool(forVersion(13, 7), true);
                                    out.writeUInt32(forVersion(14, 11), 140);
                                    out.writeFloat(forVersion(773, 733), -2.5f);
                                    out.writeBool(forVersion(896, 27), true);
                                    out.writeUInt32(forVersion(1028, 1218), -1);
                                    out.writeUInt32(forVersion(1071, 1468), 1071);
                                    out.writeUInt32(forVersion(1274, 1247), 1274);
                                    out.writeBool(forVersion(1565, 506), true);
                                    out.writeUInt32(forVersion(1909, 1899), 1909);
                                    out.writeUInt32(forVersion(2001, 1290), 2001);
                                }));
        assertEquals(17, request.getAllFields().size());
        assertEquals(1.25f, value(request, forVersion(6, 4)));
        assertEquals(-2.5f, value(request, forVersion(773, 733)));
        assertEquals(-1L, value(request, 9));
        assertEquals(-1, value(request, forVersion(1028, 1218)));
        assertEquals(List.of(1071), value(request, forVersion(1071, 1468)));
        assertEquals(2001, value(request, forVersion(2001, 1290)));
        assertTrue(request.getUnknownFields().asMap().isEmpty());
        var bytes =
                wire(
                        out -> {
                            out.writeEnum(forVersion(1, 2), 99);
                            out.writeInt32(forVersion(2, 9), -1);
                            out.writeUInt32(forVersion(3, 13), 44);
                            out.writeBool(forVersion(4, 6), true);
                            out.writeUInt32(forVersion(5, 11), 500);
                            out.writeUInt32(forVersion(6, 15), -1);
                            out.writeBool(forVersion(11, 5), true);
                            out.writeUInt64(forVersion(12, 1), -1L);
                            out.writeBool(forVersion(13, 14), true);
                        });
        var response = parse("MusicGameBookSettleRsp", bytes);
        assertEquals(99, ((Descriptors.EnumValueDescriptor) value(response, forVersion(1, 2))).getNumber());
        assertEquals(-1, value(response, forVersion(2, 9)));
        assertEquals(-1L, value(response, forVersion(12, 1)));
        assertEquals(9, response.getAllFields().size());
        assertTrue(response.getUnknownFields().asMap().isEmpty());
        // Packed normalization is expected; unknown enum values remain ordinary field values.
        assertEquals(response, parse("MusicGameBookSettleRsp", response.toByteArray()));
    }

    @Test
    void recommendationsCarryTheirOwnBriefAndSocialTypes() throws Exception {
        var social =
                wire(
                        out -> {
                            for (int number : new int[] {7, 8, 11, 14, 15})
                                out.writeUInt32(number, number * 100);
                        });
        var brief =
                wire(
                        out -> {
                            out.writeUInt32(1, 1);
                            out.writeUInt64(3, -1L);
                            out.writeByteArray(4, social);
                            out.writeBool(6, true);
                            out.writeUInt32(12, 999);
                            out.writeString(14, "演奏者");
                            out.writeUInt32(519, 519);
                            out.writeString(1038, "曲谱");
                            out.writeUInt32(1216, 41);
                            out.writeUInt32(1296, 42);
                            out.writeString(1755, "签名");
                            out.writeUInt32(1886, -1);
                        });
        var response =
                parse(
                        "GetRecommendedMusicGameBookRsp",
                        wire(
                                out -> {
                                    out.writeByteArray(7, brief);
                                    out.writeByteArray(7, brief);
                                }));
        var list = (List<?>) value(response, 7);
        assertEquals(2, list.size());
        var nested = (Message) list.get(0);
        assertEquals(schema("MusicGameBookBriefInfo"), nested.getDescriptorForType());
        assertEquals(-1L, value(nested, 3));
        assertEquals("演奏者", value(nested, 14));
        assertEquals(List.of(41), value(nested, 1216));
        assertEquals(List.of(42), value(nested, 1296));
        assertEquals(-1, value(nested, 1886));
        var counters = (Message) value(nested, 4);
        assertEquals(schema("MusicGameBookSocial"), counters.getDescriptorForType());
        assertEquals(1500, value(counters, 15));
        assertTrue(nested.getUnknownFields().asMap().isEmpty());
        assertTrue(counters.getUnknownFields().asMap().isEmpty());
        assertNotEquals(schema("UgcMusicBriefInfo"), nested.getDescriptorForType());
    }
}
