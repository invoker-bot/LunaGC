package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.PathfindingEnterSceneRspOuterClass.PathfindingEnterSceneRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public class PacketPathfindingEnterSceneRsp extends BasePacket {

    public PacketPathfindingEnterSceneRsp(int clientSequence, Retcode result) {
        super(PacketOpcodes.PathfindingEnterSceneRsp, clientSequence);
        setData(PathfindingEnterSceneRsp.newBuilder().setRetcode(result.getNumber()));
    }
}
