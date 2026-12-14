package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RegionSearchNotifyOuterClass.RegionSearchNotify;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetRegionSearchReq)
public class HandlerGetRegionSearchReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        // There are no active region search events on this server.
        var snapshot = new BasePacket(PacketOpcodes.RegionSearchNotify);
        snapshot.setData(RegionSearchNotify.newBuilder().setUid(session.getPlayer().getUid()));
        session.send(snapshot);
    }
}
