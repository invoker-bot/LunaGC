package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SetNameCardRspOuterClass.SetNameCardRsp;

public class PacketSetNameCardRsp extends BasePacket {

    public PacketSetNameCardRsp(int nameCardId) {
        this(nameCardId, 0);
    }

    public PacketSetNameCardRsp(int nameCardId, int retcode) {
        super(PacketOpcodes.SetNameCardRsp);

        setData(SetNameCardRsp.newBuilder().setNameCardId(nameCardId).setRetcode(retcode));
    }
}
