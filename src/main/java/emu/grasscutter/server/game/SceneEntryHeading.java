package emu.grasscutter.server.game;

import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;

/** Only the stationary echo of the initial 7.2 avatar pose may reuse its saved heading. */
public final class SceneEntryHeading {
    private record Spawn(EntityAvatar actor, int token, Position position, float yaw, Float firstEcho) {
        boolean matches(float reported) {
            if (firstEcho != null) return reported == firstEcho;
            // Rejoins can truncate on either side of a float boundary. Match the two
            // exact conversions, never an angular tolerance around the saved heading.
            return reported == yaw || reported == echo(yaw) || reported == echo(Math.nextDown(yaw));
        }

        private static float echo(float angle) {
            short wrapped = (short) (angle / 180f * Short.MAX_VALUE);
            float decoded = wrapped / (float) Short.MAX_VALUE * 180f;
            return decoded < 0 ? decoded + 360f : decoded;
        }
    }
    private volatile Spawn spawn;

    void clear() {
        spawn = null;
    }

    public void begin(EntityAvatar actor) {
        clear();
        if (actor == null || actor.getScene() == null
                || actor.getScene().getSceneType() != SceneType.SCENE_WORLD) return;
        var rotation = actor.getRotation();
        float yaw = rotation.getY();
        if (!(yaw > 180 && yaw < 360) || rotation.getX() != 0 || rotation.getZ() != 0) return;

        // CN 7.2 stores a half turn in 32767 units. An unsigned angle crossing the
        // signed-short boundary wraps at 65536 instead of 65534, losing two units.
        int unit = Math.round((yaw - 360f) / 180f * Short.MAX_VALUE);
        if (unit / (float) Short.MAX_VALUE * 180f + 360f != yaw) return;
        spawn = new Spawn(actor, actor.getPlayer().getEnterSceneToken(),
                new Position(actor.getPosition()), yaw, null);
    }

    public Position rotation(Player player, GameEntity entity, MotionInfo motion) {
        var rotation = new Position(motion.getRot());
        var initial = spawn;
        if (initial == null) return rotation;
        if (entity != initial.actor) {
            if (entity instanceof EntityAvatar other && other.getPlayer() == player) clear();
            return rotation;
        }
        if (initial.actor.getPlayer() != player || initial.token != player.getEnterSceneToken()
                || player.getScene() != entity.getScene()
                || player.getTeamManager().getActiveTeam().isEmpty()
                || player.getTeamManager().getCurrentAvatarEntity() != initial.actor
                || player.getRotation().getY() != initial.yaw || !stationary(initial, motion)
                || rotation.getX() != 0 || rotation.getZ() != 0
                || !initial.matches(rotation.getY())) {
            // Any actual turn or movement ends the correction for this entry.
            spawn = null;
            return rotation;
        }
        if (initial.firstEcho == null && rotation.getY() != initial.yaw) {
            // Once a representation is known, even a one-unit turn away from it counts.
            spawn = new Spawn(initial.actor, initial.token, initial.position, initial.yaw, rotation.getY());
        }
        return rotation.setY(initial.yaw);
    }

    private static boolean stationary(Spawn initial, MotionInfo motion) {
        switch (motion.getState()) {
            case MotionState_MOTION_NONE, MotionState_MOTION_RESET, MotionState_MOTION_STANDBY -> {}
            default -> { return false; }
        }
        var speed = motion.getSpeed();
        var pos = motion.getPos();
        return motion.hasPos() && motion.hasRot()
                && speed.getX() == 0 && speed.getY() == 0 && speed.getZ() == 0
                && pos.getX() == initial.position.getX() && pos.getZ() == initial.position.getZ()
                && Math.abs(pos.getY() - initial.position.getY()) <= 0.001f;
    }
}
