package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;

import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.EvtBeingHitInfoOuterClass.EvtBeingHitInfo;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Independent vectors from the pinned native tag trees; these are not client captures. */
class AttackResultProtocol71Test {
    private Descriptors.Descriptor schema(String name) throws Exception {
        return (Descriptors.Descriptor)
                Class.forName("emu.grasscutter.net.proto." + name + "OuterClass$" + name)
                        .getMethod("getDescriptor")
                        .invoke(null);
    }

    static java.util.stream.Stream<Arguments> nativeFields() {
        String rows = forVersion(
                """
        AttackResult,element_type,1,UINT32
        AttackResult,damage,2,FLOAT
        AttackResult,hit_collision,4,MESSAGE
        AttackResult,anim_event_id,5,STRING
        AttackResult,ability_identifier,7,MESSAGE
        AttackResult,hit_eff_result,8,MESSAGE
        AttackResult,attacker_id,9,UINT32
        AttackResult,defense_id,10,UINT32
        AttackResult,LOPDFFOBMKD,11,UINT32
        AttackResult,AFPBFDHCDNK,12,UINT32
        AttackResult,ADHABOOLHMK,13,MESSAGE
        AttackResult,hit_retreat_angle_compat,14,INT32
        AttackResult,GPJCOMLMMCL,15,BOOL
        AttackResult,EGANPEDGKNP,17,UINT32
        AttackResult,CNHIFLOKNDJ,120,FLOAT
        AttackResult,KNAOCDCIJNO,184,UINT32
        AttackResult,FEKDLEBIFJG,259,FLOAT
        AttackResult,BGJEAEJIFPB,266,UINT32
        AttackResult,BEJNEFGFKDJ,345,BOOL
        AttackResult,PGPBACPJGNM,425,MESSAGE
        AttackResult,MDECMKGHDAK,496,FLOAT
        AttackResult,BAPFFBDFHBF,564,UINT32
        AttackResult,MAJCFLAEOEG,567,BOOL
        AttackResult,IPFLGNKFEAC,616,UINT32
        AttackResult,EKDNPKHMJIE,623,UINT32
        AttackResult,JILIGGDCLDH,748,UINT32
        AttackResult,JACFHPIOPPB,921,UINT32
        AttackResult,JPKAJEILEHI,989,BOOL
        AttackResult,LFDKHNJBIHP,1227,FLOAT
        AttackResult,OHPEIAGBOIK,1313,UINT32
        AttackResult,LMJFBGECCJF,1391,UINT32
        AttackResult,HOFKMPGIHFC,1436,MESSAGE
        AttackResult,EFBFOAOJADK,1567,MESSAGE
        AttackResult,PGCOOCEBKEK,1572,FLOAT
        AttackResult,_int_motion_info,1775,MESSAGE
        AttackResult,BDLPAOBHMJH,1825,UINT32
        AttackResult,GIHFBEIJHPB,1831,BOOL
        AttackResult,JBEADCOMPAH,1837,UINT32
        AttackResult,EPNBAAHLILJ,1850,UINT32
        AttackResult,BNBBLJCDMPJ,1975,UINT32
        HitCollision,NJKLJHDFGMG,1,FLOAT
        HitCollision,hit_collider_type,5,ENUM
        HitCollision,hit_point,9,MESSAGE
        HitCollision,FHFGJMFHCIJ,11,FLOAT
        HitCollision,hit_dir,12,MESSAGE
        HitCollision,EIHNKFAPOGM,13,FLOAT
        HitCollision,hit_box_index,15,INT32
        AttackHitEffectResult,dgedhlmbpca,1,UINT32
        AttackHitEffectResult,APDAHHOOLAA,2,FLOAT
        AttackHitEffectResult,LNJOFMNBLDI,6,FLOAT
        AttackHitEffectResult,NAKEMGBNBED,8,FLOAT
        AttackHitEffectResult,FDBKFJEIJPG,10,FLOAT
        AttackHitEffectResult,FEPJABMLCPF,13,UINT32
        """,
                """
        AttackResult,attacker_id,1,UINT32
        AttackResult,element_type,2,UINT32
        AttackResult,hit_eff_result,3,MESSAGE
        AttackResult,defense_id,4,UINT32
        AttackResult,hit_collision,5,MESSAGE
        AttackResult,AFPBFDHCDNK,6,UINT32
        AttackResult,OIADPJAHEEM,7,BOOL
        AttackResult,GIDIADLNDOI,8,MESSAGE
        AttackResult,hit_retreat_angle_compat,11,INT32
        AttackResult,anim_event_id,12,STRING
        AttackResult,ability_identifier,13,MESSAGE
        AttackResult,damage,14,FLOAT
        AttackResult,FIIDNNLBACL,15,UINT32
        AttackResult,KLGNJBCKNCJ,90,MESSAGE
        AttackResult,BNBBLJCDMPJ,155,UINT32
        AttackResult,AFBMJFKFJDA,310,UINT32
        AttackResult,KCIJKDEDEED,409,FLOAT
        AttackResult,FLOGOPGAKEC,547,UINT32
        AttackResult,AHKAEHEINMP,550,UINT32
        AttackResult,KKGPAMNCLED,592,UINT32
        AttackResult,GAGNDJPHBAJ,626,BOOL
        AttackResult,OHPEIAGBOIK,636,UINT32
        AttackResult,FHKOACBPIEL,778,FLOAT
        AttackResult,IOOBNJDHFBG,801,FLOAT
        AttackResult,_int_motion_info,867,MESSAGE
        AttackResult,MLEDHFFKCJK,897,FLOAT
        AttackResult,DJDFPPNBKBD,905,UINT32
        AttackResult,GEHNGBHDAAE,938,BOOL
        AttackResult,JMANAAHCPKF,975,UINT32
        AttackResult,IIPKCIOCKCI,1075,UINT32
        AttackResult,EONNJOFFKHF,1384,FLOAT
        AttackResult,ALDBFNANMIB,1496,UINT32
        AttackResult,NMLKNLCMDOK,1564,UINT32
        AttackResult,NCHKEOJGBDP,1612,UINT32
        AttackResult,IICJFMLDFEE,1629,MESSAGE
        AttackResult,NDADKAEOFCP,1777,UINT32
        AttackResult,CLKPHCOANDN,1826,BOOL
        AttackResult,GDAMMLMFAKJ,1847,BOOL
        AttackResult,JILIGGDCLDH,1900,UINT32
        AttackResult,BFHJBPLGPCC,1995,MESSAGE
        HitCollision,GOELAFMKOEH,2,FLOAT
        HitCollision,hit_box_index,3,INT32
        HitCollision,LHJNEELBNDP,7,FLOAT
        HitCollision,hit_point,9,MESSAGE
        HitCollision,hit_dir,10,MESSAGE
        HitCollision,hit_collider_type,12,ENUM
        HitCollision,EJNHJPNKJAF,14,FLOAT
        AttackHitEffectResult,HBLLGOPLFGF,2,FLOAT
        AttackHitEffectResult,DPBAKMBGMGA,3,FLOAT
        AttackHitEffectResult,HHGPHDIPJCH,8,FLOAT
        AttackHitEffectResult,INAJKOBMMMJ,10,FLOAT
        AttackHitEffectResult,HLPICLHKFLJ,13,UINT32
        AttackHitEffectResult,GCBLMPFBICI,14,UINT32
        """);
        return rows.lines()
                .map(row -> row.split(","))
                .map(fields -> Arguments.of(fields[0], fields[1], Integer.parseInt(fields[2]), fields[3]));
    }

    @ParameterizedTest
    @MethodSource("nativeFields")
    void fieldsMatchTheNativeParser(String message, String name, int number, String type)
            throws Exception {
        var field = schema(message).findFieldByName(name);
        assertNotNull(field, message + "." + name);
        assertEquals(number, field.getNumber());
        assertEquals(Descriptors.FieldDescriptor.Type.valueOf(type), field.getType());
        assertEquals(number == forVersion(1313, 636), field.isRepeated());
    }

    @FunctionalInterface
    interface Body {
        void write(CodedOutputStream out) throws Exception;
    }

    private byte[] wire(Body body) {
        return assertDoesNotThrow(
                () -> {
                    var bytes = new ByteArrayOutputStream();
                    var out = CodedOutputStream.newInstance(bytes);
                    body.write(out);
                    out.flush();
                    return bytes.toByteArray();
                });
    }

    private Object value(Message message, int number) {
        var field = message.getDescriptorForType().findFieldByNumber(number);
        assertNotNull(field, "Missing native field " + number);
        return message.getField(field);
    }

    @Test
    void theThreeMessagesHaveOnlyTheirNativeFieldCounts() throws Exception {
        for (var row :
                Map.of("AttackResult", 40, "HitCollision", 7, "AttackHitEffectResult", 6)
                        .entrySet()) {
            var descriptor = schema(row.getKey());
            assertEquals(row.getValue(), descriptor.getFields().size());
            assertTrue(descriptor.getFields().stream().noneMatch(f -> f.getNumber() >= 50000));
        }
    }

    @Test
    void hitEffectsAndIntegerMotionAreTypedInsideARealHitEnvelope() throws Exception {
        var effect =
                wire(
                        out -> {
                            out.writeUInt32(forVersion(1, 14), 4);
                            out.writeFloat(2, 1.5f);
                            out.writeFloat(forVersion(6, 3), 2.5f);
                            out.writeFloat(8, 3.5f);
                            out.writeFloat(10, 4.5f);
                            out.writeUInt32(13, -1);
                        });
        var motion =
                wire(
                        out -> {
                            out.writeUInt32(1, 123);
                            out.writeUInt32(5, 456);
                        });
        var attack =
                wire(
                        out -> {
                            out.writeUInt32(forVersion(9, 1), 101);
                            out.writeUInt32(forVersion(10, 4), 202);
                            out.writeUInt32(forVersion(1, 2), 5);
                            out.writeFloat(forVersion(2, 14), 123.5f);
                            out.writeString(forVersion(5, 12), "Attack01");
                            out.writeByteArray(forVersion(8, 3), effect);
                            out.writeByteArray(forVersion(1775, 867), motion);
                        });
        var envelope =
                EvtBeingHitInfo.parseFrom(
                        wire(
                                out -> {
                                    out.writeUInt32(forVersion(3, 1), 7);
                                    out.writeUInt32(forVersion(4, 9), 8);
                                    out.writeByteArray(forVersion(7, 12), attack);
                                }));
        var result = envelope.getAttackResult();
        assertEquals(101, result.getAttackerId());
        assertEquals(202, result.getDefenseId());
        assertEquals(5, result.getElementType());
        assertEquals(123.5f, result.getDamage());
        assertEquals("Attack01", result.getAnimEventId());
        assertEquals(4, value(result.getHitEffResult(), forVersion(1, 14)));
        assertEquals(2.5f, value(result.getHitEffResult(), forVersion(6, 3)));
        assertEquals(3.5f, value(result.getHitEffResult(), 8));
        assertEquals(4.5f, value(result.getHitEffResult(), 10));
        assertEquals(-1, value(result.getHitEffResult(), 13));
        assertEquals(123, result.getIntMotionInfo().getEntityId());
        assertEquals(456, result.getIntMotionInfo().getSceneTime());
        assertTrue(result.getUnknownFields().asMap().isEmpty());
        assertEquals(envelope, EvtBeingHitInfo.parseFrom(envelope.toByteArray()));
    }

    @Test
    void allThreeCollisionFloatsUseTheirCurrentTags() throws Exception {
        var collision =
                wire(
                        out -> {
                            out.writeFloat(forVersion(1, 2), 1.25f);
                            out.writeFloat(forVersion(11, 7), 2.25f);
                            out.writeFloat(forVersion(13, 14), 3.25f);
                            out.writeInt32(forVersion(15, 3), -7);
                        });
        var result = AttackResult.parseFrom(wire(out -> out.writeByteArray(forVersion(4, 5), collision)));
        assertEquals(1.25f, value(result.getHitCollision(), forVersion(1, 2)));
        assertEquals(2.25f, value(result.getHitCollision(), forVersion(11, 7)));
        assertEquals(3.25f, value(result.getHitCollision(), forVersion(13, 14)));
        assertEquals(-7, result.getHitCollision().getHitBoxIndex());
        assertTrue(result.getHitCollision().getUnknownFields().asMap().isEmpty());
    }

    @Test
    void bothNativeVectorsAndAllFiveFlagsAreAccessible() throws Exception {
        int[] flags = V72 ? new int[] {7, 626, 938, 1826, 1847} : new int[] {15, 345, 567, 989, 1831};
        var vector =
                wire(
                        out -> {
                            out.writeFloat(1, 1);
                            out.writeFloat(2, -2);
                            out.writeFloat(3, 3);
                        });
        var result =
                AttackResult.parseFrom(
                        wire(
                                out -> {
                                    out.writeByteArray(forVersion(13, 8), vector);
                                    out.writeByteArray(forVersion(1436, 1629), vector);
                                    for (int tag : flags)
                                        out.writeBool(tag, true);
                                }));
        for (int tag : new int[] {forVersion(13, 8), forVersion(1436, 1629)}) {
            var nested = (Message) value(result, tag);
            assertEquals(1f, value(nested, 1));
            assertEquals(-2f, value(nested, 2));
            assertEquals(3f, value(nested, 3));
        }
        for (int tag : flags) assertEquals(true, value(result, tag));
        assertTrue(result.getUnknownFields().asMap().isEmpty());
    }

    @Test
    void unsignedWordUsesCanonicalFiveByteEncoding() throws Exception {
        byte[] nativeWord = new byte[] {(byte) forVersion(96, 48), -1, -1, -1, -1, 15};
        var result = AttackResult.parseFrom(nativeWord);
        assertEquals(-1, result.getAFPBFDHCDNK());
        assertArrayEquals(nativeWord, result.toByteArray());
    }

    @Test
    void packedAndUnpackedRepeatedWordsAreBothAccepted() throws Exception {
        var packed =
                wire(
                        out -> {
                            out.writeUInt32NoTag(1);
                            out.writeUInt32NoTag(-1);
                        });
        var result =
                AttackResult.parseFrom(
                        wire(
                                out -> {
                                    out.writeByteArray(forVersion(1313, 636), packed);
                                    out.writeUInt32(forVersion(1313, 636), 7);
                                }));
        assertEquals(List.of(1, -1, 7), result.getOHPEIAGBOIKList());
        assertEquals(result, AttackResult.parseFrom(result.toByteArray()));
    }

    @Test
    void futureFieldsAndRetiredPlaceholdersRemainOpaque() throws Exception {
        var result =
                AttackResult.parseFrom(
                        wire(
                                out -> {
                                    out.writeUInt32(2047, 9);
                                    out.writeUInt32(50001, 7);
                                }));
        assertTrue(result.getAllFields().isEmpty());
        assertEquals(9L, result.getUnknownFields().getField(2047).getVarintList().get(0));
        assertEquals(7L, result.getUnknownFields().getField(50001).getVarintList().get(0));
        assertEquals(result, AttackResult.parseFrom(result.toByteArray()));
    }
}
