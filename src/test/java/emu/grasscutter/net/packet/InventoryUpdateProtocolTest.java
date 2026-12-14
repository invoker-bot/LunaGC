package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerTakeMaterialDeleteReturnReq;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InventoryUpdateProtocolTest {
    @BeforeEach
    void preview() {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
    }

    @Test
    void itemAndAvatarDeltasMatchThe72Client() {
        assertAll(
                () -> assertEquals(7608, PacketOpcodes.StoreItemChangeNotify),
                () -> assertEquals(24980, PacketOpcodes.StoreItemDelNotify),
                () -> assertEquals(5662, PacketOpcodes.ItemAddHintNotify),
                () -> assertEquals(3231, PacketOpcodes.AvatarAddNotify),
                () -> assertEquals(5724, PacketOpcodes.AvatarEquipChangeNotify),
                () -> assertEquals(1, StoreItemChangeNotifyOuterClass.StoreItemChangeNotify.ITEM_LIST_FIELD_NUMBER),
                () -> assertEquals(8, StoreItemChangeNotifyOuterClass.StoreItemChangeNotify.STORE_TYPE_FIELD_NUMBER),
                () -> assertEquals(15, StoreItemDelNotifyOuterClass.StoreItemDelNotify.GUID_LIST_FIELD_NUMBER),
                () -> assertEquals(9, ItemAddHintNotifyOuterClass.ItemAddHintNotify.ITEM_LIST_FIELD_NUMBER),
                () -> assertEquals(5, ItemAddHintNotifyOuterClass.ItemAddHintNotify.REASON_FIELD_NUMBER),
                () -> assertEquals(4, AvatarAddNotifyOuterClass.AvatarAddNotify.AVATAR_FIELD_NUMBER),
                () -> assertEquals(10, AvatarEquipChangeNotifyOuterClass.AvatarEquipChangeNotify.AVATAR_GUID_FIELD_NUMBER),
                () -> assertEquals(11, AvatarEquipChangeNotifyOuterClass.AvatarEquipChangeNotify.EQUIP_GUID_FIELD_NUMBER));
    }

    @Test
    void bagAndSeedQueriesReplyWithoutGrantingItemsAndRejectUnknownKinds() throws Exception {
        var packets = new ArrayList<BasePacket>();
        var session = new GameSession(null) {
            @Override public void send(BasePacket packet) { packets.add(packet); }
        };
        var handler = new HandlerTakeMaterialDeleteReturnReq();
        assertEquals(5678, handler.getClass().getAnnotation(Opcodes.class).value());
        assertEquals(1, TakeMaterialDeleteReturnReqOuterClass.TakeMaterialDeleteReturnReq.TYPE_FIELD_NUMBER);
        for (byte[] request : List.of(new byte[0], new byte[] {8, 1}, new byte[] {8, 99})) {
            handler.handle(session, new byte[0], request);
        }
        assertEquals(3, packets.size());
        for (var reply : packets) assertEquals(3007, reply.getOpcode());
        assertArrayEquals(new byte[0], packets.get(0).getData());
        assertArrayEquals(new byte[0], packets.get(1).getData());
        var failure = UnknownFieldSet.parseFrom(packets.get(2).getData());
        assertNotEquals(0L, failure.getField(8).getVarintList().get(0).longValue());
    }
}
