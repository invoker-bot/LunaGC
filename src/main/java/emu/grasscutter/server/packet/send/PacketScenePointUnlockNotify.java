package emu.grasscutter.server.packet.send;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.ScenePointUnlockNotifyOuterClass.ScenePointUnlockNotify;

public class PacketScenePointUnlockNotify extends BasePacket {
    private PacketScenePointUnlockNotify() {
        super(PacketOpcodes.ScenePointUnlockNotify);
    }

    /** A quest lock hides the point without publishing a discovery. */
    public static PacketScenePointUnlockNotify lock(int sceneId, int pointId) {
        var packet = new PacketScenePointUnlockNotify();
        packet.setData(
                ScenePointUnlockNotify.newBuilder()
                        .setSceneId(sceneId)
                        .addLockedPointList(pointId)
                        .addHidePointList(pointId));
        return packet;
    }

    /** A quest release clears the hide flag and restores the point in the same update. */
    public static PacketScenePointUnlockNotify releaseQuestLock(int sceneId, int pointId) {
        var packet = new PacketScenePointUnlockNotify();
        packet.setData(
                ScenePointUnlockNotify.newBuilder()
                        .setSceneId(sceneId)
                        .addUnhidePointList(pointId)
                        .addPointList(pointId));
        return packet;
    }

    public PacketScenePointUnlockNotify(int sceneId, int pointId) {
        super(PacketOpcodes.ScenePointUnlockNotify);

        ScenePointUnlockNotify.Builder p =
                ScenePointUnlockNotify.newBuilder().setSceneId(sceneId).addPointList(pointId);

        this.setData(p);
    }

    public PacketScenePointUnlockNotify(int sceneId, Iterable<Integer> pointIds) {
        super(PacketOpcodes.ScenePointUnlockNotify);

        ScenePointUnlockNotify.Builder p =
                ScenePointUnlockNotify.newBuilder().setSceneId(sceneId).addAllPointList(pointIds);

        this.setData(p);
    }
}
