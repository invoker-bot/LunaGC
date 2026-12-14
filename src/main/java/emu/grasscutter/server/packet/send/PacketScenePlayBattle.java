package emu.grasscutter.server.packet.send;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ScenePlayBattleInfoListNotifyOuterClass.ScenePlayBattleInfoListNotify;
import emu.grasscutter.net.proto.ScenePlayBattleInfoNotifyOuterClass.ScenePlayBattleInfoNotify;
import emu.grasscutter.net.proto.ScenePlayBattleInfoOuterClass.ScenePlayBattleInfo;
import emu.grasscutter.net.proto.ScenePlayBattleInterruptNotifyOuterClass.ScenePlayBattleInterruptNotify;
import emu.grasscutter.net.proto.ScenePlayBattleResultNotifyOuterClass.ScenePlayBattleResultNotify;
import emu.grasscutter.net.proto.ScenePlayBattleUidOpNotifyOuterClass.ScenePlayBattleUidOpNotify;

import java.util.List;

/** Scene battle notifications use the selected client profile's commands and nested fields. */
public final class PacketScenePlayBattle {
    private PacketScenePlayBattle() {}

    public static BasePacket info(ScenePlayBattleInfo info) {
        var packet = new BasePacket(PacketOpcodes.ScenePlayBattleInfoNotify);
        packet.setData(ScenePlayBattleInfoNotify.newBuilder().setBattleInfo(info).build());
        return packet;
    }

    public static BasePacket list(List<ScenePlayBattleInfo> infos) {
        var packet = new BasePacket(PacketOpcodes.ScenePlayBattleInfoListNotify);
        packet.setData(
                ScenePlayBattleInfoListNotify.newBuilder().addAllBattleInfoList(infos).build());
        return packet;
    }

    public static BasePacket interrupt(int playType, int playId, int state) {
        var packet = new BasePacket(PacketOpcodes.ScenePlayBattleInterruptNotify);
        packet.setData(
                ScenePlayBattleInterruptNotify.newBuilder()
                        .setPlayType(playType)
                        .setPlayId(playId)
                        .setInterruptState(state)
                        .build());
        return packet;
    }

    public static BasePacket result(ScenePlayBattleResultNotify result) {
        var packet = new BasePacket(PacketOpcodes.ScenePlayBattleResultNotify);
        if (BuildConfig.VERSION.equals("7.2.0")) {
            // The 7.2 picture is known. Two legacy scalar fields cannot yet be distinguished.
            var current = result.toBuilder();
            for (var member : current.getSettlePlayerInfoListBuilderList()) {
                member.clearHeadImage().clearStatisticId();
            }
            result = current.build();
        }
        packet.setData(result);
        return packet;
    }

    public static BasePacket uidOp(ScenePlayBattleUidOpNotify operation) {
        var packet = new BasePacket(PacketOpcodes.ScenePlayBattleUidOpNotify);
        packet.setData(operation);
        return packet;
    }
}
