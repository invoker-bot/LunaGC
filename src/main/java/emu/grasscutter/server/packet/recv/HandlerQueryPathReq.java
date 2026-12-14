package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.QueryPathReqOuterClass.QueryPathReq;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketQueryPathRsp;

@Opcodes(PacketOpcodes.QueryPathReq)
public class HandlerQueryPathReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var req = QueryPathReq.parseFrom(payload);
        int sequence = PacketHead.parseFrom(header).getClientSequenceId();
        var player = session.getPlayer();
        var result = validate(req, player.getSceneId());
        Vector destination = null;
        if (result == Retcode.RET_SUCC) {
            int limit = switch (req.getQueryType()) {
                case OptionType_OPTION_FIRST_CAN_GO, OPTION_FIRST_CAN_GO_SUCCESS_ONLY ->
                        Math.min(64, req.getDestinationPosCount());
                default -> 1;
            };
            for (int i = 0; i < limit; i++) {
                var candidate = req.getDestinationPos(i);
                if (finite(candidate) && !session.getSceneObstacles().blocks(
                        player.getSceneId(), player.getEnterSceneToken(), req.getSourcePos(), candidate)) {
                    destination = candidate;
                    break;
                }
            }
            if (destination == null) result = Retcode.RET_PATHFINDING_DESTINATION_NOT_EXIST;
        }
        session.send(new PacketQueryPathRsp(req, sequence, result, destination));
    }

    private static Retcode validate(QueryPathReq req, int sceneId) {
        if (sceneId <= 0 || (req.getSceneId() != 0 && req.getSceneId() != sceneId)) {
            return Retcode.RET_PATHFINDING_ERROR_SCENE;
        }
        if (!req.hasSourcePos() || !finite(req.getSourcePos())
                || req.getQueryType() == QueryPathReq.OptionType.UNRECOGNIZED) {
            return Retcode.RET_PATHFINDING_DATA_NOT_EXIST;
        }
        if (req.getDestinationPosCount() == 0) {
            return Retcode.RET_PATHFINDING_DESTINATION_NOT_EXIST;
        }
        return Retcode.RET_SUCC;
    }

    private static boolean finite(Vector position) {
        return Float.isFinite(position.getX()) && Float.isFinite(position.getY())
                && Float.isFinite(position.getZ());
    }
}
