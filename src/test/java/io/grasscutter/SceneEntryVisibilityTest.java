package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.SceneEntityAppearNotifyOuterClass.SceneEntityAppearNotify;
import emu.grasscutter.net.proto.SceneEntityDisappearNotifyOuterClass.SceneEntityDisappearNotify;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.server.game.GameSession;
import java.util.*;
import org.junit.jupiter.api.*;

class SceneEntryVisibilityTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private AbilityTestFixture fixture;
    private Scene scene;
    private AbilityTestFixture.TestPlayer host, guest;

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        // Use the real Scene broadcasts, with only the final session write substituted.
        scene = new Scene(fixture.scene.getWorld(), fixture.scene.getSceneData(), false);
        host = join(10001);
        guest = join(10002);
        host.setSceneLoadState(SceneLoadState.LOADED);
        scene.addEntity(host.getTeamManager().getCurrentAvatarEntity());
        scene.showOtherEntities(host);
        host.packets.clear();
        guest.packets.clear();
    }

    @AfterEach
    void close() {
        fixture.close();
    }

    private AbilityTestFixture.TestPlayer join(int uid) {
        var player = new AbilityTestFixture.TestPlayer();
        player.setUid(uid);
        player.setWorld(scene.getWorld());
        player.setScene(scene);
        player.setEnterSceneToken(100);
        player.setSceneLoadState(SceneLoadState.LOADING);
        player.setSession(new GameSession(null) {
            @Override public void send(BasePacket packet) { player.sendPacket(packet); }
        });
        var avatar = new Avatar() {
            @Override public Player getPlayer() { return player; }
            @Override public void save() {}
        };
        player.getTeamManager().getActiveTeam().add(new EntityAvatar(scene, avatar) {
            @Override public void initAbilities() {}
            @Override public SceneEntityInfo toProto() { return info(getId()); }
        });
        scene.getPlayers().add(player);
        return player;
    }

    private static SceneEntityInfo info(int id) {
        return SceneEntityInfo.newBuilder().setEntityId(id).build();
    }

    private AbilityTestFixture.TestEntity object(int id) {
        var entity = new AbilityTestFixture.TestEntity(scene) {
            @Override public SceneEntityInfo toProto() { return info(getId()); }
        };
        entity.setId(id);
        entity.setGroupId(133003105);
        return entity;
    }

    private List<Integer> appeared(AbilityTestFixture.TestPlayer player) throws Exception {
        var ids = new ArrayList<Integer>();
        for (var packet : player.packets) {
            if (packet.getOpcode() != PacketOpcodes.SceneEntityAppearNotify) continue;
            SceneEntityAppearNotify.parseFrom(packet.getData()).getEntityListList()
                    .forEach(entry -> ids.add(entry.getEntityId()));
        }
        return ids;
    }

    @Test
    void onlyTheJoiningClientDefersLiveEntitiesUntilItsAvatarAndSnapshot() throws Exception {
        var prior = object(901);
        scene.addEntity(prior);
        guest.setSceneLoadState(SceneLoadState.INIT);
        scene.addEntities(List.of(object(902), object(903)));
        scene.removeEntity(prior);
        assertEquals(List.of(901, 902, 903), appeared(host));
        assertEquals(V72 ? List.of() : List.of(901, 902, 903), appeared(guest));
        for (var p : List.of(host, guest)) {
            var removals = new ArrayList<Integer>();
            for (var packet : p.packets) {
                if (packet.getOpcode() == PacketOpcodes.SceneEntityDisappearNotify)
                    removals.addAll(SceneEntityDisappearNotify.parseFrom(packet.getData()).getEntityListList());
            }
            assertEquals(p == host || !V72 ? List.of(901) : List.of(), removals);
        }
        guest.setSceneLoadState(SceneLoadState.LOADED);
        var self = guest.getTeamManager().getCurrentAvatarEntity();
        scene.addEntity(self);
        scene.addEntity(object(904));
        if (V72) assertEquals(List.of(self.getId()), appeared(guest));
        scene.showOtherEntities(guest);
        scene.addEntity(object(905));
        assertEquals(List.of(901, 902, 903, self.getId(), 904, 905), appeared(host));
        var ids = appeared(guest);
        if (V72) {
            assertEquals(self.getId(), ids.get(0));
            assertEquals(Set.of(self.getId(), host.getTeamManager().getCurrentAvatarEntity().getId(),
                    902, 903, 904, 905), new HashSet<>(ids));
            assertEquals(6, ids.size());
        } else {
            assertEquals(2, Collections.frequency(ids, 902));
        }
    }

    @Test
    void aLargeEntryUsesTheSameBatchLimitAsStreaming() throws Exception {
        var objects = new ArrayList<AbilityTestFixture.TestEntity>();
        for (int id = 1200; id < 1430; id++) objects.add(object(id));
        scene.addEntities(objects);
        guest.packets.clear();
        guest.setSceneLoadState(SceneLoadState.LOADED);
        scene.showOtherEntities(guest);
        var sizes = new ArrayList<Integer>();
        for (var packet : guest.packets) {
            if (packet.getOpcode() == PacketOpcodes.SceneEntityAppearNotify)
                sizes.add(SceneEntityAppearNotify.parseFrom(packet.getData()).getEntityListCount());
        }
        assertEquals(V72 ? List.of(100, 100, 31) : List.of(231), sizes);
        assertEquals(231, new HashSet<>(appeared(guest)).size());
    }

    @Test
    void changingTheEntryTokenStopsDeltasUntilTheNewSnapshot() throws Exception {
        scene.addEntity(object(911));
        host.setEnterSceneToken(101);
        scene.addEntity(object(912));
        assertEquals(V72 ? List.of(911) : List.of(911, 912), appeared(host));
        scene.showOtherEntities(host);
        scene.addEntity(object(913));
        assertEquals(V72 ? 1 : 2, Collections.frequency(appeared(host), 912));
        assertEquals(1, Collections.frequency(appeared(host), 913));
    }
}
