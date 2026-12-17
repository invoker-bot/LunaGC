package emu.grasscutter.game.shop;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.*;
import org.junit.jupiter.api.Test;

class CosmeticProtocolTest {
    @Test
    void weaponChangeUsesVerifiedNativeRequestTags() throws Exception {
        // 7.1 OKMBNFFPBBD serializer 0x15182c620 and codec initializer 0x15182c9e0.
        var request =
                AvatarChangeWeaponSkinReqOuterClass.AvatarChangeWeaponSkinReq.parseFrom(
                        fixture("080132020102", "4a0201026001"));
        assertEquals(1, request.getWeaponSkinId());
        assertEquals(java.util.List.of(1L, 2L), request.getAvatarGuidListList());
        assertEquals(forVersion(24702, 25745), PacketOpcodes.AvatarChangeWeaponSkinReq);
        assertEquals(forVersion(575, 9892), PacketOpcodes.AvatarChangeWeaponSkinRsp);
    }

    @Test
    void ownershipUsesNativeIdsAndDetailedAppearanceList() throws Exception {
        // 7.1 NEHBIICNOHP parser 0x153c2da50; FGGMBMEIIAE serializer 0x15287e6d0.
        var data =
                AvatarWeaponSkinDataNotifyOuterClass.AvatarWeaponSkinDataNotify.parseFrom(
                        fixture("0a0408096807120107", "120410095007720107"));
        assertEquals(9, data.getWeaponSkinList(0).getExpireTime());
        assertEquals(7, data.getWeaponSkinList(0).getWeaponSkinId());
        assertEquals(java.util.List.of(7), data.getWeaponSkinIdListList());
    }

    @Test
    void traceChangeNotifyContainsTheSceneEntity() throws Exception {
        assertEquals(
                forVersion(1, 6),
                AvatarTraceEffectChangeNotifyOuterClass.AvatarTraceEffectChangeNotify.getDescriptor()
                        .findFieldByName("entity_info")
                        .getNumber());
        assertEquals(forVersion(9539, 26603), PacketOpcodes.AvatarChangeTraceEffectNotify);
        assertEquals(
                forVersion(14, 9),
                AvatarGainTraceEffectNotifyOuterClass.AvatarGainTraceEffectNotify.getDescriptor()
                        .findFieldByName("_trace_effect_id")
                        .getNumber());
    }
}
