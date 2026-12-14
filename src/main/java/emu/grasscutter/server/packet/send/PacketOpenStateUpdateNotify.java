package emu.grasscutter.server.packet.send;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.player.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.OpenStateUpdateNotifyOuterClass.OpenStateUpdateNotify;

/*
   Must be sent on login for openStates to work
   Tells the client to update its openStateMap for the keys sent. value is irrelevant
*/
public class PacketOpenStateUpdateNotify extends BasePacket {

    public PacketOpenStateUpdateNotify(Player player) {
        super(PacketOpcodes.OpenStateUpdateNotify);

        OpenStateUpdateNotify.Builder proto = OpenStateUpdateNotify.newBuilder();

        GameData.getOpenStateList()
                .forEach(
                        state -> {
                            int id = state.getId();
                            if ((id == 45) && !GAME_OPTIONS.resinOptions.resinUsage) {
                                proto.putOpenStateMap(45, 0); // Remove resin from map
                                return;
                            }
                            // If the player has an open state stored in their map, then it would
                            // always override any default value
                            if (player.getOpenStates().containsKey(id)) {
                                proto.putOpenStateMap(
                                        id, player.getProgressManager().getOpenState(id));
                            }
                            // The 7.2 direct-start client gets stuck on the beach behind
                            // the starter boundary. Publish 47 without finishing quest 35001.
                            else if (id == 47 && BuildConfig.VERSION.equals("7.2.0")
                                    && player.getSceneId() == 3 && !GAME_OPTIONS.newAccountIntro.enabled) {
                                proto.putOpenStateMap(id, 1);
                            } else if (PlayerProgressManager.isDefaultOpenState(state)) {
                                proto.putOpenStateMap(id, 1);
                            }
                        });

        this.setData(proto);
    }
}
