package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ObstacleModifyNotifyOuterClass.ObstacleModifyNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ObstacleModifyNotify)
public class HandlerObstacleModifyNotify extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        if (!BuildConfig.VERSION.equals("7.2.0") || payload == null || payload.length > 512 * 1024) return;
        var player = session.getPlayer();
        if (player == null) return;
        try {
            var delta = ObstacleModifyNotify.parseFrom(payload);
            session.getSceneObstacles().apply(player.getSceneId(), player.getEnterSceneToken(), delta);
        } catch (InvalidProtocolBufferException malformed) {
            // A truncated one-way batch cannot invalidate the previous scene snapshot.
        }
    }
}
