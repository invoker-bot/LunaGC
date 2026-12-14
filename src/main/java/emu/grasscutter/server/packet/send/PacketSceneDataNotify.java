package emu.grasscutter.server.packet.send;

import com.google.protobuf.CodedOutputStream;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.WorldRegions;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.SceneDataNotifyOuterClass.SceneDataNotify;
import java.io.ByteArrayOutputStream;

public class PacketSceneDataNotify extends BasePacket {

    public PacketSceneDataNotify(Player player) {
        super(PacketOpcodes.SceneDataNotify);
        int sceneId = player.getSceneId();
        if (!BuildConfig.VERSION.equals("7.2.0")) {
            this.setData(legacyPayload(sceneId));
            return;
        }
        // This snapshot replaces the tags previously sent in PlayerWorldSceneInfoListNotify.
        this.setData(SceneDataNotify.newBuilder()
                .setSceneId(sceneId)
                .setLimitedRegionInfo(WorldRegions.forScene(sceneId))
                .addAllSceneTagIdList(WorldRegions.sceneTags(player, sceneId)));
    }

    private static byte[] legacyPayload(int sceneId) {
        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(16);
            CodedOutputStream cos = CodedOutputStream.newInstance(baos);
            if (sceneId != 0) cos.writeUInt32(3, sceneId);
            cos.flush();
            return baos.toByteArray();
        } catch (Exception e) {
            throw new RuntimeException("PacketSceneDataNotify.build failed", e);
        }
    }
}
