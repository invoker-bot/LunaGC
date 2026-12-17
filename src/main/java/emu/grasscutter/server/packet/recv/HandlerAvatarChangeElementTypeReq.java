package emu.grasscutter.server.packet.recv;

import emu.grasscutter.data.GameData;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarChangeElementTypeReqOuterClass.AvatarChangeElementTypeReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketAvatarChangeElementTypeRsp;

/** Apply a region change only to an existing active avatar in that scene. */
@Opcodes(PacketOpcodes.AvatarChangeElementTypeReq)
public class HandlerAvatarChangeElementTypeReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = AvatarChangeElementTypeReq.parseFrom(payload);
        var area = GameData.getWorldAreaDataMap().get(req.getAreaId());

        var player = session.getPlayer();
        if (area == null
                || player == null
                || req.getSceneId() <= 0
                || req.getSceneId() != player.getSceneId()
                || req.getSceneId() != area.getSceneId()
                || area.getElementType() == null
                || area.getElementType().getDepotIndex() <= 0) {
            session.send(new PacketAvatarChangeElementTypeRsp(Retcode.RET_SVR_ERROR_VALUE));
            return;
        }

        var team = player.getTeamManager();
        // getCurrentAvatarEntity() creates a main character when the team is empty.
        var party = team.getActiveTeamSnapshot();
        int index = team.getCurrentCharacterIndex();
        var active = index >= 0 && index < party.size() ? party.get(index).getAvatar() : null;
        if (active == null || !active.changeElement(area.getElementType())) {
            session.send(new PacketAvatarChangeElementTypeRsp(Retcode.RET_SVR_ERROR_VALUE));
            return;
        }

        // Success
        session.send(new PacketAvatarChangeElementTypeRsp());
    }
}
