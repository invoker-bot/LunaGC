package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.Descriptors.Descriptor;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.config.Configuration;
import emu.grasscutter.net.proto.GetPlayerTokenReqOuterClass.GetPlayerTokenReq;
import emu.grasscutter.net.proto.GetPlayerTokenRspOuterClass.GetPlayerTokenRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.PlayerDataNotifyOuterClass.PlayerDataNotify;
import emu.grasscutter.net.proto.PlayerLoginRspOuterClass.PlayerLoginRsp;
import emu.grasscutter.net.proto.PlayerPropNotifyOuterClass.PlayerPropNotify;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerPingReq;
import emu.grasscutter.server.packet.recv.HandlerPlayerLoginReq;
import emu.grasscutter.server.packet.send.PacketStoreWeightLimitNotify;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.List;
import org.junit.jupiter.api.Test;

class ClientProtocolBootstrapTest {
    private static final boolean PREVIEW = BuildConfig.VERSION.equals("7.2.0");

    @Test
    void distinctDisabledMessagesRetainDiagnosticNamesWithoutBecomingRoutable() throws Exception {
        if (!PREVIEW) return;
        var field = GameSession.class.getDeclaredField("missingCmdIdReported");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        var logged = (java.util.Set<String>) field.get(null);
        var previous = java.util.Set.copyOf(logged);
        try {
            var session = new GameSession(null);
            session.send(new BasePacket(PacketOpcodes.UnnamedOpcode21870));
            session.send(new BasePacket(PacketOpcodes.UnnamedOpcode24410));
            assertTrue(logged.contains("PacketUnnamedOpcode21870"));
            assertTrue(logged.contains("PacketUnnamedOpcode24410"));
            assertEquals("UNKNOWN", PacketOpcodesUtils.getOpcodeName(PacketOpcodes.UnnamedOpcode21870));
        } finally {
            logged.retainAll(previous);
        }
    }

    @Test
    void widgetGadgetSnapshotNeverReplacesTheLunchBoxAndEquipmentSlots() {
        var packet = new emu.grasscutter.server.packet.send.PacketWidgetGadgetAllDataNotify();
        assertEquals(PREVIEW ? 6583 : 23698, packet.getOpcode());
        assertNotEquals(PacketOpcodes.AllWidgetDataNotify, packet.getOpcode());
    }

    @Test
    void packCapacityIncludesTheLimitsShownByTheSelectedClient() throws Exception {
        Grasscutter.getConfig();
        var caps = Configuration.INVENTORY_LIMITS;
        var packet = new PacketStoreWeightLimitNotify();
        var fields = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of((long) caps.all), fields.getField(PREVIEW ? 2 : 6).getVarintList());
        if (PREVIEW) {
            assertEquals(22609, packet.getOpcode());
            assertEquals(List.of((long) caps.weapons), fields.getField(9).getVarintList());
            assertEquals(List.of((long) caps.relics), fields.getField(1).getVarintList());
            assertEquals(List.of((long) caps.furniture), fields.getField(5).getVarintList());
            assertEquals(List.of((long) caps.materials), fields.getField(14).getVarintList());
            assertTrue(fields.asMap().keySet().stream().noneMatch(tag -> tag >= 50000));
        } else {
            assertEquals(List.of((long) caps.relics), fields.getField(50002).getVarintList());
            assertEquals(List.of((long) caps.furniture), fields.getField(50004).getVarintList());
            assertFalse(fields.hasField(9));
            assertFalse(fields.hasField(14));
        }
    }

    @Test
    void tokenExchangeUsesTheSelectedWireTags() {
        assertTag(GetPlayerTokenReq.getDescriptor(), "account_uid", 10, 9);
        assertTag(GetPlayerTokenReq.getDescriptor(), "account_token", 8, 2);
        assertTag(GetPlayerTokenReq.getDescriptor(), "key_id", 1811, 1184);
        assertTag(GetPlayerTokenReq.getDescriptor(), "client_rand_key", 651, 623);
        assertTag(GetPlayerTokenRsp.getDescriptor(), "retcode", 10, 14);
        assertTag(GetPlayerTokenRsp.getDescriptor(), "secret_key_seed", 15, 7);
        assertTag(GetPlayerTokenRsp.getDescriptor(), "key_id", 427, 440);
        assertTag(GetPlayerTokenRsp.getDescriptor(), "server_rand_key", 554, 477);
        assertTag(GetPlayerTokenRsp.getDescriptor(), "sign", 487, 208);
    }

    @Test
    void pingHandlerAcceptsTheWirePayloadAndRepliesWithTheClientSequence() throws Exception {
        var payload = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(payload);
        wire.writeUInt32(PREVIEW ? 13 : 7, 410);
        wire.writeUInt32(PREVIEW ? 14 : 12, 17);
        wire.flush();

        var handler = new HandlerPingReq();
        assertEquals(PREVIEW ? 26605 : 20324, handler.getClass().getAnnotation(Opcodes.class).value());
        // Initialize language defaults before a standalone GameSession loads Configuration.
        Grasscutter.getConfig();
        var session = new PingSession();
        var header = PacketHead.newBuilder().setClientSequenceId(73).build();
        handler.handle(session, header.toByteArray(), payload.toByteArray());

        assertEquals(410, session.getClientTime());
        var packet = session.reply;
        assertNotNull(packet);
        assertEquals(PREVIEW ? 25763 : 26578, Short.toUnsignedInt(ByteBuffer.wrap(packet.build()).getShort(2)));
        assertEquals(73, PacketHead.parseFrom(packet.getHeader()).getClientSequenceId());
        var reply = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of(17L), reply.getField(1).getVarintList());
        assertEquals(List.of(410L), reply.getField(PREVIEW ? 6 : 9).getVarintList());
    }

    @Test
    void disconnectNotificationKeepsTheNativeCommandAndDataField() throws Exception {
        assertEquals(PREVIEW ? 94 : 5268, PacketOpcodes.ServerDisconnectClientNotify);
        var notice = emu.grasscutter.net.proto.ServerDisconnectClientNotifyOuterClass
                .ServerDisconnectClientNotify.newBuilder().setData(1).build();
        assertArrayEquals(new byte[] {(byte) (PREVIEW ? 48 : 24), 1}, notice.toByteArray());
    }

    @Test
    void loginAndPlayerStateUseOnlyMappedOpcodesInThePreview() throws Exception {
        assertEquals(PREVIEW ? 23172 : 9282, HandlerPlayerLoginReq.class.getAnnotation(Opcodes.class).value());
        assertEquals(PREVIEW ? 20835 : 4026, PacketOpcodes.PlayerLoginRsp);
        assertEquals(PREVIEW ? 7193 : 3272, PacketOpcodes.PlayerDataNotify);
        assertEquals(PREVIEW ? 22660 : 21436, PacketOpcodes.PlayerPropNotify);
        assertTag(PlayerLoginRsp.getDescriptor(), "retcode", 9, 8);
        assertTag(PlayerLoginRsp.getDescriptor(), "res_version_config", 1911, 61);
        assertTag(PlayerDataNotify.getDescriptor(), "prop_map", 8, 6);
        assertTag(PlayerDataNotify.getDescriptor(), "nick_name", 13, 8);
        assertTag(PlayerPropNotify.getDescriptor(), "prop_map", 2, 8);

        if (PREVIEW) {
            var expected = new java.util.Properties();
            try (var input = getClass().getResourceAsStream("/client-protocol/7.2.0/opcodes.properties")) {
                assertNotNull(input);
                expected.load(input);
            }
            var active = new java.util.Properties();
            for (var field : PacketOpcodes.class.getFields()) {
                if (field.getType() == int.class && field.getInt(null) > 0) {
                    active.setProperty(field.getName(), Integer.toString(field.getInt(null)));
                }
            }
            assertEquals(expected, active);
            assertEquals(27748, PacketOpcodes.PlayerEnterSceneNotify);
            assertEquals(5046, PacketOpcodes.EnterSceneReadyReq);
            assertEquals(26760, PacketOpcodes.PostEnterSceneRsp);
            assertEquals(7857, PacketOpcodes.DungeonRestartReq);
        } else {
            assertEquals(9381, PacketOpcodes.DungeonRestartReq);
        }
    }

    private static void assertTag(Descriptor descriptor, String field, int legacyTag, int previewTag) {
        assertEquals(PREVIEW ? previewTag : legacyTag, descriptor.findFieldByName(field).getNumber(), field);
    }

    private static final class PingSession extends GameSession {
        private BasePacket reply;

        private PingSession() {
            super(null);
        }

        @Override
        public void send(BasePacket packet) {
            reply = packet;
        }
    }
}
