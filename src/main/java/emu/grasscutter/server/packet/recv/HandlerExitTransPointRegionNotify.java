package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ExitTransPointRegionNotifyOuterClass.ExitTransPointRegionNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ExitTransPointRegionNotify)
public final class HandlerExitTransPointRegionNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        if (payload == null || payload.length == 0) return;
        try {
            var hint = ExitTransPointRegionNotify.parseFrom(payload);
            session.getPlayer().getSotsManager().handleTransPointRegionHint(hint.getSceneId(), hint.getPointId());
        } catch (InvalidProtocolBufferException ignored) {
            // An incomplete one-way hint cannot change the recovery cycle.
        }
    }
}
