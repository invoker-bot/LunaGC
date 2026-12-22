package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.EntityAiKillSelfNotifyOuterClass.EntityAiKillSelfNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.EntityAiKillSelfNotify)
public final class HandlerEntityAiKillSelfNotify extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        var player = session.getPlayer();
        if (player == null || player.getSession() != session || payload == null || payload.length == 0) return;
        var scene = player.getScene();
        if (scene == null) return;
        try {
            var report = EntityAiKillSelfNotify.parseFrom(payload);
            scene.handleEntityAiHint(player, report.getEntityId());
        } catch (InvalidProtocolBufferException ignored) {
            // An incomplete one-way report has no effect.
        }
    }
}
