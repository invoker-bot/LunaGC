package emu.grasscutter.server.packet.send;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.home.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.HomeMarkPointNotifyOuterClass.HomeMarkPointNotify;
import emu.grasscutter.net.proto.HomeMarkPointSceneDataOuterClass.HomeMarkPointSceneData;
import java.util.Collection;
import java.util.Objects;

public class PacketHomeMarkPointNotify extends BasePacket {
    public PacketHomeMarkPointNotify(Player player) {
        super(PacketOpcodes.HomeMarkPointNotify);

        var proto = HomeMarkPointNotify.newBuilder();
        var world = player.getCurHomeWorld();
        var owner = world == null ? player : world.getHost();
        if (owner != null && (world == null || world.getHome() == owner.getHome())) {
            var layout = HomeLayout.current(owner);
            layout.scenes().forEach(scene -> {
                var data = HomeMarkPointSceneData.newBuilder()
                        .setSceneId(scene.getSceneId())
                        .setModuleId(layout.moduleId());
                // Both 7.2 vectors have the same wire shape and no verified semantic mapping yet.
                if (scene == layout.outdoor() && !BuildConfig.VERSION.equals("7.2.0")) {
                    var loaded = world == null ? null : world.getScenes().get(scene.getSceneId());
                    var config = loaded == null ? null : loaded.getScriptManager().getConfig();
                    var born = config == null ? scene.getBornPos() : config.born_pos;
                    if (born != null) data.setSafePointPos(born.toProto());
                    if (scene.getDjinnPos() != null) data.setTeapotSpiritPos(scene.getDjinnPos().toProto());
                }
                HomeLayout.blocks(scene)
                        .filter(HomeBlockItem::isUnlocked)
                        .map(HomeBlockItem::getMarkPointProtoFactories)
                        .flatMap(Collection::stream)
                        .filter(HomeMarkPointProtoFactory::isProtoConvertible)
                        .map(HomeMarkPointProtoFactory::toMarkPointProto)
                        .filter(Objects::nonNull)
                        .forEach(data::addFurnitureList);
                proto.addMarkPointDataList(data);
            });
        }
        setData(proto);
    }
}
