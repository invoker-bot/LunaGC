package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.EnterTransPointRegionNotifyOuterClass.EnterTransPointRegionNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.EnterTransPointRegionNotify)
public final class HandlerEnterTransPointRegionNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        if (payload == null || payload.length == 0) return;
        try {
            var hint = EnterTransPointRegionNotify.parseFrom(payload);
            session.getPlayer().getSotsManager().handleTransPointRegionHint(hint.getSceneId(), hint.getPointId());
        } catch (InvalidProtocolBufferException ignored) {
            // An incomplete one-way hint cannot change the recovery cycle.
        }
    }
}
