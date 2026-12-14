package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SceneEntityDrownRspOuterClass.SceneEntityDrownRsp;

public class PacketSceneEntityDrownRsp extends BasePacket {

    public PacketSceneEntityDrownRsp(int entityId, Retcode result, int sequence) {
        super(PacketOpcodes.SceneEntityDrownRsp, sequence);
        setData(SceneEntityDrownRsp.newBuilder().setEntityId(entityId).setRetcode(result.getNumber()));
    }
}
