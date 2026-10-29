package emu.grasscutter.game.world;

import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.net.proto.VisionTypeOuterClass.VisionType;
import emu.grasscutter.server.packet.send.PacketSceneEntityDisappearNotify;
import java.util.*;

/** Finish ordinary monster death visuals even if the client's death animation does not finish. */
final class MonsterModelCleanup {
    private final Scene scene;
    private final Map<Integer, Integer> pending = new HashMap<>();

    MonsterModelCleanup(Scene scene) { this.scene = scene; }

    void onEntityAdded(int entityId) {
        synchronized (scene) {
            var task = pending.remove(entityId);
            if (task != null) scene.getScheduler().cancelTask(task);
        }
    }

    void afterDeath(EntityMonster monster) {
        synchronized (scene) {
            if (monster.getScene() != scene || monster.getMonsterData() == null
                    || monster.getMonsterData().getType() != MonsterType.MONSTER_ORDINARY
                    || scene.getEntityById(monster.getId()) != null) return;
            var config = monster.getConfigEntityMonster();
            var combat = config == null ? null : config.getCombat();
            var die = combat == null ? null : combat.getDie();
            double seconds = die == null ? 0 : die.getDieForceDisappearTime();
            // A disabled deadline can be intentional for a scripted death/transition.
            if (!Double.isFinite(seconds) || seconds <= 0) return;
            if (die.isHasAnimatorDie() && Double.isFinite(die.getDieEndTime()))
                seconds = Math.max(seconds, die.getDieEndTime());

            int entityId = monster.getId();
            onEntityAdded(entityId);
            var packet = new PacketSceneEntityDisappearNotify(monster, VisionType.VisionType_VISION_REMOVE);
            int ticks = (int) Math.min(Integer.MAX_VALUE, Math.ceil(seconds * 1000 /
                    Math.max(1, emu.grasscutter.config.Configuration.GAME_INFO.tickRateMs)));
            int[] taskId = new int[1];
            taskId[0] = scene.getScheduler().scheduleDelayedTask(() -> {
                synchronized (scene) {
                    // Cancellation also invalidates a callback already fetched by the scheduler.
                    if (!Objects.equals(pending.get(entityId), taskId[0])) return;
                    pending.remove(entityId);
                    if (scene.getWorld().getScenes().get(scene.getId()) != scene
                            || scene.getScriptManager().isDestroyed()
                            || scene.getEntityById(entityId) != null) return;
                    // Only clear the visual. Never repeat damage, loot or quest/death callbacks.
                    scene.broadcastPacket(packet);
                }
            }, ticks);
            pending.put(entityId, taskId[0]);
        }
    }
}
