package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.NavigationPingRspOuterClass.NavigationPingRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.PathfindingPingReq)
public final class HandlerPathfindingPingReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        session.send(reply(PacketOpcodes.PathfindingPingRsp, header, payload));
    }

    static BasePacket reply(int opcode, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var response = new BasePacket(opcode, sequence);
        var status = NavigationPingRsp.newBuilder();
        if (payload == null || payload.length != 0) status.setRetcode(Retcode.RET_FAIL_VALUE);
        response.setData(status);
        return response;
    }
}
