package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.UpdatePlayerShowNameCardListRspOuterClass;
import java.util.List;

public class PacketUpdatePlayerShowNameCardListRsp extends BasePacket {
    public PacketUpdatePlayerShowNameCardListRsp(List<Integer> cardIds) {
        this(cardIds, 0);
    }

    public PacketUpdatePlayerShowNameCardListRsp(List<Integer> cardIds, int retcode) {
        super(PacketOpcodes.UpdatePlayerShowNameCardListRsp);

        var rsp =
                UpdatePlayerShowNameCardListRspOuterClass.UpdatePlayerShowNameCardListRsp.newBuilder()
                        .addAllShowNameCardIdList(cardIds)
                        .setRetcode(retcode)
                        .build();

        this.setData(rsp);
    }
}
