package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.server.packet.send.PacketTeamHexenzirkelChangeNotify;
import org.junit.jupiter.api.Test;

class TeamHexenzirkelProtocolTest {
    @Test
    void partyChangesAlwaysIncludeTheNestedStateEvenWhenClearingTheBonus() {
        boolean v72 = BuildConfig.VERSION.equals("7.2.0");
        var clear = new PacketTeamHexenzirkelChangeNotify(0);
        if (!v72) {
            assertTrue(clear.getOpcode() < 0);
            assertArrayEquals(new byte[] {0x0a, 0}, clear.getData());
            return;
        }
        assertEquals(25838, clear.getOpcode());
        assertNotEquals(PacketOpcodes.TeamMoonPhaseChangeNotify, clear.getOpcode());
        assertArrayEquals(new byte[] {0x4a, 0}, clear.getData());
        for (byte count = 1; count <= 4; count++) {
            var packet = new PacketTeamHexenzirkelChangeNotify(count);
            assertEquals(25838, packet.getOpcode());
            assertArrayEquals(new byte[] {0x4a, 2, 8, count}, packet.getData());
        }
    }
}
