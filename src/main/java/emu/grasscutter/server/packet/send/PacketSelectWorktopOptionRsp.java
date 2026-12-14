package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SelectWorktopOptionRspOuterClass.SelectWorktopOptionRsp;

public class PacketSelectWorktopOptionRsp extends BasePacket {

    public PacketSelectWorktopOptionRsp(int entityId, int optionId) {
        this(entityId, optionId, Retcode.RET_SUCC);
    }

    public PacketSelectWorktopOptionRsp(int entityId, int optionId, Retcode result) {
        super(PacketOpcodes.SelectWorktopOptionRsp);

        SelectWorktopOptionRsp proto =
                SelectWorktopOptionRsp.newBuilder()
                        .setGadgetEntityId(entityId)
                        .setOptionId(optionId)
                        .setRetcode(result.getNumber())
                        .build();

        this.setData(proto);
    }
}
