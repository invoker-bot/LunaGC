package emu.grasscutter.game.systems;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto._AvatarExtraLevelNotifyOuterClass._AvatarExtraLevelNotify;
import emu.grasscutter.net.proto._AvatarExtraLevelUpgradeReqOuterClass._AvatarExtraLevelUpgradeReq;
import emu.grasscutter.net.proto._AvatarExtraLevelUpgradeRspOuterClass._AvatarExtraLevelUpgradeRsp;
import emu.grasscutter.server.game.GameServerPacketHandler;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class AvatarExtraLevelProtocolTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
    }

    @Test
    void nativeExtraLevelRequestHasARegisteredHandler() throws Exception {
        // 7.1 BJFOLACFLPH's literal getter 0x150885070 returns 0x1eeb.
        assertEquals(forVersion(7915, 3595), PacketOpcodes._AvatarExtraLevelUpgradeReq);
        var registry = new GameServerPacketHandler(PacketHandler.class);
        var field = GameServerPacketHandler.class.getDeclaredField("handlers");
        field.setAccessible(true);
        var handlers = (Int2ObjectMap<?>) field.get(registry);
        assertNotNull(handlers.get(forVersion(7915, 3595)), "The native cap breakthrough request must be routed");
    }

    @Test
    void nativeRequestContainsTheRequiredCurrentLevelAndAvatarGuid() throws Exception {
        // 7.1 writer 0x150884e20 emits tags 0x40 / 0x60; UI sender uses row DEJBOJMHHJB.
        var request =
                _AvatarExtraLevelUpgradeReq.parseFrom(fixture("405a60ac02", "385a60ac02"));
        assertEquals(300, request.getAvatarGuid());
        assertEquals(90, request.getRequireLevel());
    }

    @Test
    void nativeResponseAndNotificationFieldsArePreserved() throws Exception {
        // 7.1 readers 0x147eacbc0 / 0x14d42ffe0; packet getters return 5633 / 3528.
        assertEquals(forVersion(5633, 5936), PacketOpcodes._AvatarExtraLevelUpgradeRsp);
        assertEquals(forVersion(3528, 28743), PacketOpcodes._AvatarExtraLevelNotify);
        var response =
                _AvatarExtraLevelUpgradeRsp.parseFrom(
                        fixture("105f185a78ac02", "08ac02405a685f"));
        assertEquals(0, response.getRetcode());
        assertEquals(300, response.getAvatarGuid());
        assertEquals(90, response.getOldLevel());
        assertEquals(95, response.getCurLevel());
        var notify =
                _AvatarExtraLevelNotify.parseFrom(fixture("085f10ac02582a", "18ac02505f582a"));
        assertEquals(95, notify.getExtraLevel());
        assertEquals(300, notify.getAvatarGuid());
        assertEquals(42, notify.getEntityId());
    }
}
