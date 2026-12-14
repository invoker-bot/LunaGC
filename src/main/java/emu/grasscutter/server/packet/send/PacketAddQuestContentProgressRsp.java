package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AddQuestContentProgressRspOuterClass;

public class PacketAddQuestContentProgressRsp extends BasePacket {

    public PacketAddQuestContentProgressRsp(int contentType) {
        this(contentType, 0);
    }

    public PacketAddQuestContentProgressRsp(int contentType, int retcode) {
        super(PacketOpcodes.AddQuestContentProgressRsp);

        var proto = AddQuestContentProgressRspOuterClass.AddQuestContentProgressRsp.newBuilder();

        proto.setContentType(contentType).setRetcode(retcode);

        this.setData(proto);
    }
}
