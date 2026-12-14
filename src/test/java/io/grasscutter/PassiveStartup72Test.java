package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.packet.recv.*;
import org.junit.jupiter.api.*;

class PassiveStartup72Test extends QuestTestFixture {
    @BeforeEach
    void session() {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        player.getSession().setPlayer(player);
    }

    @Test
    void inactiveFeaturesReturnAnEmptyStateToTheRequestingSession() throws Exception {
        checkEmpty(new HandlerGetAllSceneGalleryInfoReq(), 346, 29016);
        checkEmpty(new HandlerReunionBriefInfoReq(), 4610, 20945);
        checkEmpty(new HandlerAnecdoteGetDataReq(), 29625, 20976);
    }

    private void checkEmpty(PacketHandler handler, int opcode, int reply) throws Exception {
        player.packets.clear();
        assertEquals(opcode, handler.getClass().getAnnotation(Opcodes.class).value());
        handler.handle(player.getSession(), new byte[0], new byte[0]);
        assertEquals(1, player.packets.size());
        var packet = player.packets.get(0);
        assertEquals(reply, packet.getOpcode());
        packet.build();
        assertEquals(0, packet.getData().length);
    }

    @Test
    void inputDeviceReportsAreSessionLocalAndUnknownValuesDoNotReplaceAValidDevice() throws Exception {
        var session = player.getSession();
        var handler = new HandlerUiSettingInputTypeNotify();
        assertEquals(0, session.getInputType().getNumber());
        handler.handle(session, new byte[0], new byte[] {8, 1});
        assertEquals(1, session.getInputType().getNumber());
        handler.handle(session, new byte[0], new byte[] {8, 2});
        assertEquals(2, session.getInputType().getNumber());
        handler.handle(session, new byte[0], new byte[] {8, 99});
        assertEquals(2, session.getInputType().getNumber());
        assertTrue(player.packets.isEmpty());
    }

    @Test
    void theClientUsesKeyboardTagOneAndAnEmptyTimeUnlock() {
        assertEquals(1419, PacketOpcodes.UiSettingInputTypeNotify);
        assertEquals(4743, PacketOpcodes.ClientLockGameTimeNotify);
        assertEquals(12, emu.grasscutter.net.proto.ClientLockGameTimeNotifyOuterClass
                .ClientLockGameTimeNotify.IS_LOCK_FIELD_NUMBER);
    }
}
