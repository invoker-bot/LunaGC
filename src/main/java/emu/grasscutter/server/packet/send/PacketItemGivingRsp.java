package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ItemGivingRspOuterClass.ItemGivingRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;

public final class PacketItemGivingRsp extends BasePacket {
    public PacketItemGivingRsp(int givingId, int groupId, Retcode code) {
        super(PacketOpcodes.ItemGivingRsp);
        setData(ItemGivingRsp.newBuilder()
                .setGivingId(givingId)
                .setGivingGroupId(groupId)
                .setRetcode(code.getNumber()));
    }
}
