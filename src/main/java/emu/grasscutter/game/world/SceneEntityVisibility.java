package emu.grasscutter.game.world;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSceneEntityAppearNotify;
import emu.grasscutter.server.packet.send.PacketSceneEntityDisappearNotify;
import java.util.*;

/**
 * Publish the world to each player after its own avatar. Group loads during entry are already
 * represented in the initial snapshot. A Lua group can cover a whole coastline, so wildlife
 * also follows each observer's vision range while the full group stays alive for scripts.
 * Access to views is serialized by the scene monitor, alongside entity add/remove.
 */
final class SceneEntityVisibility {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private final Scene scene;
    private final Map<Player, View> views = new IdentityHashMap<>();

    private record View(GameSession session, int token, Set<EntityMonster> visible) {
        boolean current(Player player) {
            return player.getSession() == session && player.getEnterSceneToken() == token
                    && player.getSceneLoadState() == SceneLoadState.LOADED;
        }
    }

    SceneEntityVisibility(Scene scene) {
        this.scene = scene;
    }

    boolean perPlayer() {
        return V72 && scene.getSceneType() == SceneType.SCENE_WORLD;
    }

    boolean awaitingSnapshot(Player player) {
        if (!perPlayer()) return false;
        synchronized (scene) {
            var view = views.get(player);
            return view == null || !view.current(player);
        }
    }

    boolean manages(GameEntity entity) {
        return V72 && entity instanceof EntityMonster monster
                && monster.getGroupId() > 0 && monster.getMetaMonster() != null
                && monster.getOwnerEntityId() == 0 && monster.getMonsterData() != null
                && monster.getMonsterData().getType() == MonsterType.MONSTER_ENV_ANIMAL
                && scene.getSceneType() == SceneType.SCENE_WORLD;
    }

    /** Ordinary monsters are broadcast to the whole scene. Ambient wildlife has per-player views. */
    boolean visibleTo(Player player, EntityMonster monster) {
        if (!manages(monster)) return true;
        synchronized (scene) {
            var view = views.get(player);
            return view != null && view.current(player) && view.visible.contains(monster);
        }
    }

    private static boolean nearby(Player player, EntityMonster animal) {
        var options = Grasscutter.getConfig().server.game.visionOptions;
        if (options == null || options.length == 0) return false;
        int level = animal.getMetaMonster().vision_level;
        if (level < 0 || level >= options.length || options[level] == null) level = 0;
        if (options[level] == null) return false;
        double radius = options[level].visionRange;
        var center = player.getPosition();
        var pos = animal.getPosition();
        double dx = pos.getX() - center.getX();
        double dz = pos.getZ() - center.getZ();
        return radius > 0 && dx * dx + dz * dz <= radius * radius;
    }

    void enter(Player player) {
        if (!perPlayer()) return;
        synchronized (scene) {
            if (player.getSceneLoadState() != SceneLoadState.LOADED
                    || scene.getPlayers().stream().noneMatch(p -> p == player)) return;
            var view = views.get(player);
            if (view == null || !view.current(player)) {
                view = new View(player.getSession(), player.getEnterSceneToken(), new HashSet<>());
                views.put(player, view);
            }
            refresh(player, view);
        }
    }

    void leave(Player player) {
        views.remove(player);
    }

    boolean added(GameEntity entity, VisionType type) {
        if (!manages(entity)) return false;
        var animal = (EntityMonster) entity;
        if (animal.isAlive() && scene.getEntities().get(animal.getId()) == animal) {
            views.forEach((player, view) -> {
                if (view.current(player) && nearby(player, animal) && view.visible.add(animal))
                    player.sendPacket(new PacketSceneEntityAppearNotify(List.of(animal), type));
            });
        }
        return true;
    }

    boolean removed(GameEntity entity, VisionType type) {
        if (!manages(entity)) return false;
        views.forEach((player, view) -> {
            if (view.visible.remove(entity) && view.current(player))
                player.sendPacket(new PacketSceneEntityDisappearNotify(entity, type));
        });
        return true;
    }

    /** Run the departure check for one ID under the scene lock, without rescanning the group. */
    void checkDeparture(Player player, EntityMonster animal) {
        var view = views.get(player);
        if (view == null || !view.current(player) || !view.visible.contains(animal)) return;
        if (animal.isAlive() && nearby(player, animal)) return;
        view.visible.remove(animal);
        player.sendPacket(new PacketSceneEntityDisappearNotify(animal, VisionType.VisionType_VISION_REMOVE));
    }

    void refresh() {
        if (!V72) return;
        synchronized (scene) {
            views.forEach((player, view) -> {
                if (view.current(player)) refresh(player, view);
            });
        }
    }

    private void refresh(Player player, View view) {
        var out = new ArrayList<GameEntity>();
        var in = new ArrayList<GameEntity>();
        for (var it = view.visible.iterator(); it.hasNext(); ) {
            var animal = it.next();
            var registered = scene.getEntities().get(animal.getId());
            if (registered != animal || !animal.isAlive()
                    || !manages(animal) || !nearby(player, animal)) {
                it.remove();
                // Removal callbacks can reuse an ID before the next streaming pass.
                if (registered == null || registered == animal) out.add(animal);
            }
        }
        for (var entity : scene.getEntities().values()) {
            if (!manages(entity)) continue;
            var animal = (EntityMonster) entity;
            if (animal.isAlive() && nearby(player, animal) && view.visible.add(animal)) in.add(animal);
        }
        if (!out.isEmpty())
            player.sendPacket(new PacketSceneEntityDisappearNotify(out, VisionType.VisionType_VISION_REMOVE));
        if (!in.isEmpty())
            player.sendPacket(new PacketSceneEntityAppearNotify(in, VisionType.VisionType_VISION_MEET));
    }
}
