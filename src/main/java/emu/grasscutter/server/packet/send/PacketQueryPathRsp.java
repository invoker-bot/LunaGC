package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QueryPathReqOuterClass.QueryPathReq;
import emu.grasscutter.net.proto.QueryPathRspOuterClass.QueryPathRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;

public class PacketQueryPathRsp extends BasePacket {

    public PacketQueryPathRsp(QueryPathReq req, int sequence, Retcode result) {
        super(PacketOpcodes.QueryPathRsp, sequence);
        var proto = QueryPathRsp.newBuilder().setQueryId(req.getQueryId()).setRetcode(result.getNumber());
        if (result == Retcode.RET_SUCC) {
            // Direct segment fallback only. Terrain and moving obstacles require a navigation mesh.
            proto.addCorners(coordinates(req.getSourcePos()))
                    .addCorners(coordinates(req.getDestinationPos(0)))
                    .setQueryStatus(QueryPathRsp.PathStatusType.PathStatusType_STATUS_SUCC);
        }
        setData(proto);
    }

    private static Vector coordinates(Vector position) {
        return Vector.newBuilder().setX(position.getX()).setY(position.getY()).setZ(position.getZ()).build();
    }
}
