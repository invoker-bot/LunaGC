package emu.grasscutter.server.packet.send;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetMapAreaRspOuterClass.GetMapAreaRsp;
import emu.grasscutter.net.proto.MapAreaInfoOuterClass.MapAreaInfo;
import java.util.stream.IntStream;

public class PacketGetMapAreaRsp extends BasePacket {

    public PacketGetMapAreaRsp() {
        super(PacketOpcodes.GetMapAreaRsp);

        GetMapAreaRsp.Builder p = GetMapAreaRsp.newBuilder();
        IntStream areas = BuildConfig.VERSION.equals("7.2.0")
                ? GameData.getMapAreaDataMap().keySet().intStream().filter(id -> id > 0).sorted()
                : IntStream.rangeClosed(1, 200);
        areas.forEach(id -> p.addMapAreaInfoList(MapAreaInfo.newBuilder().setMapAreaId(id).setIsOpen(true)));

        this.setData(p);
    }
}
