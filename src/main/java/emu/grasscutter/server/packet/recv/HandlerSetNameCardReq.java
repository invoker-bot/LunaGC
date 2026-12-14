package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SetNameCardReqOuterClass.SetNameCardReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSetNameCardRsp;

@Opcodes(PacketOpcodes.SetNameCardReq)
public class HandlerSetNameCardReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        int retcode;
        try {
            int id = SetNameCardReq.parseFrom(payload).getNameCardId();
            retcode = player.selectNameCard(id) ? 0 : Retcode.RET_NAME_CARD_NOT_UNLOCKED_VALUE;
        } catch (InvalidProtocolBufferException malformed) {
            retcode = Retcode.RET_FAIL_VALUE;
        }
        session.send(new PacketSetNameCardRsp(player.getNameCardId(), retcode).buildHeader(sequence));
    }
}
