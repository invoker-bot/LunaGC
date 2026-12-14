package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.BeyondArchiveListNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetBeyondArchiveListReq)
public final class HandlerGetBeyondArchiveListReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        if (payload == null || payload.length != 0 || session.getPlayer().getUid() <= 0) return;
        // No user-published Beyond archives are hosted here. This list is separate from player saves.
        var list = new BasePacket(PacketOpcodes.BeyondArchiveListNotify);
        list.setData(BeyondArchiveListNotify.getDefaultInstance());
        session.send(list);
    }
}
