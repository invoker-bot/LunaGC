package emu.grasscutter.server.packet.recv;

import com.google.protobuf.InvalidProtocolBufferException;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.friends.PublicPlayerProfiles;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetBeyondPlayerSocialInfoReqOuterClass.GetBeyondPlayerSocialInfoReq;
import emu.grasscutter.net.proto.GetBeyondPlayerSocialInfoRspOuterClass.GetBeyondPlayerSocialInfoRsp;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import java.util.LinkedHashSet;

@Opcodes(PacketOpcodes.GetBeyondPlayerSocialInfoReq)
public class HandlerGetBeyondPlayerSocialInfoReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        if (!BuildConfig.VERSION.equals("7.2.0")) {
            session.send(new BasePacket(PacketOpcodes.GetBeyondPlayerSocialInfoRsp));
            return;
        }
        int sequence = header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId();
        var response = new BasePacket(PacketOpcodes.GetBeyondPlayerSocialInfoRsp, sequence);
        var result = GetBeyondPlayerSocialInfoRsp.newBuilder();
        try {
            var request = GetBeyondPlayerSocialInfoReq.parseFrom(payload);
            result.setParam(request.getParam());
            var uids = new LinkedHashSet<>(request.getPlayerUidListList());
            var cards = PublicPlayerProfiles.lookup(session.getServer(), uids);
            for (int uid : uids) {
                var card = cards.get(uid);
                if (card == null) result.addInvalidPlayerUidList(uid);
                else result.addBeyondPlayerSocialInfoList(card);
            }
        } catch (InvalidProtocolBufferException malformed) {
            result.setRetcode(Retcode.RET_FAIL_VALUE);
        }
        response.setData(result);
        session.send(response);
    }
}
