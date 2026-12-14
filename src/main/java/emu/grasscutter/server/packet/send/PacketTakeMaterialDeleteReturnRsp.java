package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.TakeMaterialDeleteReturnRspOuterClass.TakeMaterialDeleteReturnRsp;

public class PacketTakeMaterialDeleteReturnRsp extends BasePacket {

    public PacketTakeMaterialDeleteReturnRsp(Retcode result) {
        super(PacketOpcodes.TakeMaterialDeleteReturnRsp);
        setData(TakeMaterialDeleteReturnRsp.newBuilder().setRetcode(result.getNumber()));
    }
}
