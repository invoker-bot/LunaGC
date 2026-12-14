package emu.grasscutter.server.packet.recv;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetPlayerSocialDetailReqOuterClass.GetPlayerSocialDetailReq;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.SocialDetailOuterClass.SocialDetail;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketGetPlayerSocialDetailRsp;

@Opcodes(PacketOpcodes.GetPlayerSocialDetailReq)
public class HandlerGetPlayerSocialDetailReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        GetPlayerSocialDetailReq req = GetPlayerSocialDetailReq.parseFrom(payload);

        SocialDetail.Builder detail = session.getServer().getSocialDetailByUid(req.getUid());

        if (detail != null) {
            detail.setIsFriend(session.getPlayer().getFriendsList().isFriendsWith(req.getUid()));
        }

        var response = new PacketGetPlayerSocialDetailRsp(detail, req.getParam());
        if (BuildConfig.VERSION.equals("7.2.0")) {
            response.buildHeader(header == null ? 0 : PacketHead.parseFrom(header).getClientSequenceId());
        }
        session.send(response);
    }
}
