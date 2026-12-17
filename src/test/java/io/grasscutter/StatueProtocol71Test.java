package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;

import emu.grasscutter.game.city.CityInfoData;
import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CityInfoOuterClass.CityInfo;
import emu.grasscutter.net.proto.LevelupCityReqOuterClass.LevelupCityReq;
import emu.grasscutter.net.proto.LevelupCityRspOuterClass.LevelupCityRsp;
import emu.grasscutter.server.packet.recv.HandlerLevelupCityReq;
import emu.grasscutter.server.packet.send.PacketLevelupCityRsp;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/** Native opcode getters and wire readers/writers, independently of generated Java codecs. */
class StatueProtocol71Test {
    @Test
    void opcodesMatchNativeLiteralGettersAndHandlerRegistration() {
        // 7.1 0x14939bb40 / 0x1492c54d0 return 8352 / 26402.
        assertEquals(forVersion(8352, 9518), PacketOpcodes.LevelupCityReq);
        assertEquals(forVersion(8352, 9518), HandlerLevelupCityReq.class.getAnnotation(Opcodes.class).value());
        assertEquals(forVersion(26402, 2872), PacketOpcodes.LevelupCityRsp);
        assertEquals(forVersion(26402, 2872), new PacketLevelupCityRsp(3, 2, 5, 7, 33, 0).getOpcode());
    }

    @Test
    void requestReadsDistinctNativeItemSceneAndAreaFields() throws Exception {
        // 7.1 0x14939bb80 writes +0x20 at tag 8, +0x18 at 0x28, +0x1c at 0x40.
        var req = LevelupCityReq.parseFrom(fixture("081428034021", "781438030821"));
        assertEquals(20, req.getItemNum());
        assertEquals(3, req.getSceneId());
        assertEquals(33, req.getAreaId());
        assertEquals(UnknownFieldSet.getDefaultInstance(), req.getUnknownFields());
    }

    @Test
    void citySnapshotMatchesNativeThreeFieldWriter() throws Exception {
        // 7.1 0x14af83ee0 writes crystals at 0x18, level at 0x28, city at 0x38.
        var city = new CityInfoData(5);
        city.setLevel(2);
        city.setNumCrystal(7);
        assertArrayEquals(fixture("180728023805", "380260077005"), city.toProto().toByteArray());
        var decoded = CityInfo.parseFrom(fixture("380528021807", "700538026007"));
        assertEquals(5, decoded.getCityId());
        assertEquals(2, decoded.getLevel());
        assertEquals(7, decoded.getCrystalNum());
        assertEquals(UnknownFieldSet.getDefaultInstance(), decoded.getUnknownFields());
    }

    @Test
    void responseMatchesNativeNestedCityAndResultFields() throws Exception {
        // 7.1 Native reader 0x1492c5620: scene=8, area=0x18, city=0x2a, result=0x30.
        var packet = new PacketLevelupCityRsp(3, 2, 5, 7, 33, 0);
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(forVersion(1, 7), forVersion(3, 10), forVersion(5, 6)), wire.asMap().keySet());
        assertEquals(List.of(3L), wire.getField(forVersion(1, 7)).getVarintList());
        assertEquals(List.of(33L), wire.getField(forVersion(3, 10)).getVarintList());
        assertArrayEquals(
                fixture("180728023805", "380260077005"),
                wire.getField(forVersion(5, 6)).getLengthDelimitedList().get(0).toByteArray());
        var decoded =
                LevelupCityRsp.parseFrom(
                        fixture("080318212a061807280238053009", "3803502132063802600770054809"));
        assertEquals(3, decoded.getSceneId());
        assertEquals(33, decoded.getAreaId());
        assertEquals(5, decoded.getCityInfo().getCityId());
        assertEquals(9, decoded.getRetcode());
        assertEquals(UnknownFieldSet.getDefaultInstance(), decoded.getUnknownFields());
    }

    @Test
    void nonzeroFailureCodeIsSentAtNativeResultTag() throws Exception {
        var packet = new PacketLevelupCityRsp(3, 1, 5, 0, 33, 9);
        var wire = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(Set.of(forVersion(1, 7), forVersion(3, 10), forVersion(5, 6), forVersion(6, 9)), wire.asMap().keySet());
        assertEquals(List.of(9L), wire.getField(forVersion(6, 9)).getVarintList());
    }
}
