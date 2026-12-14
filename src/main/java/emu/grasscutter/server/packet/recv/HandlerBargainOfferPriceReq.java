package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.game.quest.QuestBargain;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BargainOfferPriceReqOuterClass.BargainOfferPriceReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketBargainOfferPriceRsp;

@Opcodes(PacketOpcodes.BargainOfferPriceReq)
public final class HandlerBargainOfferPriceReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        try {
            var req = BargainOfferPriceReq.parseFrom(payload);
            var result = new QuestBargain(session.getPlayer()).offer(req.getBargainId(), req.getPrice());
            session.send(new PacketBargainOfferPriceRsp(result));
        } catch (InvalidProtocolBufferException malformed) {
            session.send(new PacketBargainOfferPriceRsp(new QuestBargain.Result(Retcode.RET_FAIL, null)));
        }
    }
}
