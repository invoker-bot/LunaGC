package emu.grasscutter.server.packet.send;

import emu.grasscutter.game.quest.QuestBargain;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BargainOfferPriceRspOuterClass.BargainOfferPriceRsp;

public final class PacketBargainOfferPriceRsp extends BasePacket {
    public PacketBargainOfferPriceRsp(QuestBargain.Result result) {
        super(PacketOpcodes.BargainOfferPriceRsp);
        var response = BargainOfferPriceRsp.newBuilder().setRetcode(result.code().getNumber());
        var record = result.record();
        if (record != null) {
            response.setCurMood(record.getCurrentMood());
            if (record.getResult() != null) response.setBargainResult(record.getResult());
        }
        setData(response);
    }
}
