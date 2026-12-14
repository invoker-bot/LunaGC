package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneRejoinDataOuterClass.*;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.InvestigationItemQueryReq)
public final class HandlerInvestigationItemQueryReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var packet = new BasePacket(PacketOpcodes.InvestigationItemQueryRsp,
                header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        var reply = InvestigationItemQueryRsp.newBuilder();
        var request = parse(payload);
        if (request == null || session.getPlayer().getSceneId() <= 0 || request.getItemId() != 0) {
            // Nonzero items require verified resource regions. A failed query must not clear the map.
            packet.setData(reply.setRetcode(Retcode.RET_FAIL_VALUE));
            session.send(packet);
            return;
        }
        packet.setData(reply.setContext(request.getContext()));
        session.send(packet);

        // A successful response alone does not clear the client's previous item and region markers.
        var list = new BasePacket(PacketOpcodes.InvestigationItemListNotify);
        list.setData(InvestigationItemListNotify.newBuilder().setContext(request.getContext()));
        session.send(list);
    }

    private static InvestigationItemQueryReq parse(byte[] payload) {
        if (payload == null || payload.length > 4096) return null;
        try {
            var request = InvestigationItemQueryReq.parseFrom(payload);
            return request.getUnknownFields().asMap().isEmpty() ? request : null;
        } catch (InvalidProtocolBufferException malformed) {
            return null;
        }
    }
}
