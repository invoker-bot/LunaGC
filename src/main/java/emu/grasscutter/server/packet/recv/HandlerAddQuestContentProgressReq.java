package emu.grasscutter.server.packet.recv;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AddQuestContentProgressReqOuterClass.AddQuestContentProgressReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAddQuestContentProgressRsp;

@Opcodes(PacketOpcodes.AddQuestContentProgressReq)
public class HandlerAddQuestContentProgressReq extends PacketHandler {
    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = AddQuestContentProgressReq.parseFrom(payload);

        // Find all conditions in quest that are the same as the given one
        var type = QuestContent.getContentTriggerByValue(req.getContentType());
        // 7.2 uses this message to acknowledge local plots. Server-owned events, including
        // rewards, kills and waypoint activations, must still come from their own handlers.
        if (BuildConfig.VERSION.equals("7.2.0")
                && (type != QuestContent.QUEST_CONTENT_FINISH_PLOT || req.getParam() <= 0)) {
            session.send(new PacketAddQuestContentProgressRsp(req.getContentType(), Retcode.RET_FAIL_VALUE));
            return;
        }
        if (type != null) {
            session.getPlayer().getQuestManager().queueEvent(type, req.getParam());
        }

        session.send(new PacketAddQuestContentProgressRsp(req.getContentType()));
    }
}
