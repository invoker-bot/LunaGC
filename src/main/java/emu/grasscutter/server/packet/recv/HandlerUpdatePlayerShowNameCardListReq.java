package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.UpdatePlayerShowNameCardListReqOuterClass.UpdatePlayerShowNameCardListReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketUpdatePlayerShowNameCardListRsp;

@Opcodes(PacketOpcodes.UpdatePlayerShowNameCardListReq)
public class HandlerUpdatePlayerShowNameCardListReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        int retcode;
        try {
            var req = UpdatePlayerShowNameCardListReq.parseFrom(payload);
            // Do not interpret a packet with only unrecognized fields as a request to clear.
            retcode = req.getShowNameCardIdListCount() == 0 && !req.getUnknownFields().asMap().isEmpty()
                    ? Retcode.RET_FAIL_VALUE
                    : player.updateNameCardShowcase(req.getShowNameCardIdListList());
        } catch (InvalidProtocolBufferException malformed) {
            retcode = Retcode.RET_FAIL_VALUE;
        }
        session.send(new PacketUpdatePlayerShowNameCardListRsp(player.getShowNameCardInfoList(), retcode)
                .buildHeader(sequence));
    }
}
