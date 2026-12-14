package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.ToTheMoonPingReq)
public final class HandlerToTheMoonPingReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        session.send(HandlerPathfindingPingReq.reply(PacketOpcodes.ToTheMoonPingRsp, header, payload));
    }
}
