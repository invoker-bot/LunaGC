package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.game.quest.QuestItemGiving;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ItemGivingReqOuterClass.ItemGivingReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketItemGivingRsp;

@Opcodes(PacketOpcodes.ItemGivingReq)
public final class HandlerItemGivingReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) {
        final ItemGivingReq req;
        try {
            if (payload == null) throw new InvalidProtocolBufferException("Missing item delivery");
            req = ItemGivingReq.parseFrom(payload);
        } catch (InvalidProtocolBufferException malformed) {
            session.send(new PacketItemGivingRsp(0, 0, Retcode.RET_GIVING_ITEM_WRONG));
            return;
        }
        var result = new QuestItemGiving(session.getPlayer()).submit(req);
        session.send(new PacketItemGivingRsp(req.getGivingId(), result.groupId(), result.code()));
    }
}
