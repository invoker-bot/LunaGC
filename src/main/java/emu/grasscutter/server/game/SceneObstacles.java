package emu.grasscutter.server.game;

import emu.grasscutter.net.proto.ObstacleInfoOuterClass.ObstacleInfo;
import emu.grasscutter.net.proto.ObstacleModifyNotifyOuterClass.ObstacleModifyNotify;
import emu.grasscutter.net.proto.ShapeTypeOuterClass.ShapeType;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import java.util.*;

/** Client navigation hints, scoped to one connection and one scene entry. Never used for combat. */
public final class SceneObstacles {
    private static final int LIMIT = 4096;
    private Map<Integer, Obstacle> obstacles = Map.of();
    private int sceneId;
    private int token;

    synchronized void clear() {
        obstacles = Map.of();
    }

    private void enter(int id, int entry) {
        if (sceneId == id && token == entry) return;
        obstacles = Map.of();
        sceneId = id;
        token = entry;
    }

    public synchronized void apply(int id, int entry, ObstacleModifyNotify delta) {
        if (id <= 0 || delta.getSceneId() != id || delta.getAddObstaclesCount() > LIMIT
                || delta.getRemoveObstacleIdsCount() > LIMIT) return;
        enter(id, entry);
        var next = new HashMap<>(obstacles);
        for (int removed : delta.getRemoveObstacleIdsList()) next.remove(removed);
        for (var row : delta.getAddObstaclesList()) {
            int key = row.getObstacleId(); // Signed Unity instance IDs include negative values.
            if (key == 0) continue;
            if (row.getUnknownFields().hasField(6)) {
                // Platform-local coordinates have no verified world transform.
                next.remove(key);
                continue;
            }
            var obstacle = Obstacle.from(row);
            if (obstacle != null) next.put(key, obstacle);
        }
        if (next.size() <= LIMIT) obstacles = next;
    }

    public synchronized boolean blocks(int id, int entry, Vector from, Vector to) {
        enter(id, entry);
        for (var obstacle : obstacles.values()) {
            if (obstacle.intersects(from, to)) return true;
        }
        return false;
    }

    private record Point(double x, double y, double z) {
        double axis(int index) {
            return index == 0 ? x : index == 1 ? y : z;
        }
    }

    private record Obstacle(Vector center, Point half, boolean box, double x, double y, double z, double w) {
        static Obstacle from(ObstacleInfo row) {
            if (!row.hasCenter() || !row.hasExtents() || row.getShape() == ShapeType.UNRECOGNIZED) return null;
            var c = row.getCenter();
            if (!Float.isFinite(c.getX()) || !Float.isFinite(c.getY()) || !Float.isFinite(c.getZ())) return null;
            var size = row.getExtents();
            if (size.getX() <= 0 || size.getY() <= 0 || size.getZ() <= 0) return null;
            var half = new Point(size.getX() / 100d, size.getY() / 100d, size.getZ() / 100d);
            var q = row.getRotation();
            double x = q.getX(), y = q.getY(), z = q.getZ(), w = row.hasRotation() ? q.getW() : 1;
            double norm = Math.sqrt(x * x + y * y + z * z + w * w);
            if (!Double.isFinite(norm) || norm < 1e-6) return null;
            // Inverse of the normalized rotation. The incoming quaternion is rounded.
            return new Obstacle(c, half, row.getShape() == ShapeType.ShapeType_OBSTACLE_SHAPE_BOX,
                    -x / norm, -y / norm, -z / norm, w / norm);
        }

        private Point local(Vector v) {
            double a = (double) v.getX() - center.getX();
            double b = (double) v.getY() - center.getY();
            double c = (double) v.getZ() - center.getZ();
            double u = 2 * (y * c - z * b), s = 2 * (z * a - x * c), t = 2 * (x * b - y * a);
            return new Point(a + w * u + y * t - z * s, b + w * s + z * u - x * t,
                    c + w * t + x * s - y * u);
        }

        boolean intersects(Vector from, Vector to) {
            var start = local(from);
            var end = local(to);
            if (!box) return hitsCapsule(start, end);
            // Clip the segment parameter interval against each pair of box faces.
            double near = 0, far = 1;
            for (int axis = 0; axis < 3; axis++) {
                double origin = start.axis(axis), delta = end.axis(axis) - origin;
                double radius = half.axis(axis);
                if (delta == 0) {
                    if (Math.abs(origin) > radius) return false;
                    continue;
                }
                double first = (-radius - origin) / delta, last = (radius - origin) / delta;
                near = Math.max(near, Math.min(first, last));
                far = Math.min(far, Math.max(first, last));
                if (near > far) return false;
            }
            return true;
        }

        private boolean hitsCapsule(Point a, Point b) {
            double radius = Math.max(half.x, half.z);
            double tip = Math.max(0, half.y - radius);
            double dx = b.x - a.x, dy = b.y - a.y, dz = b.z - a.z;
            double radial = dx * dx + dz * dz, length = radial + dy * dy;
            double offset = -(a.x * dx + a.z * dz);
            // Minimum distance to the vertical axis or either spherical end cap.
            double t = radial == 0 ? 0 : clamp(offset / radial);
            if (Math.abs(a.y + t * dy) <= tip
                    && square(a.x + t * dx) + square(a.z + t * dz) <= square(radius)) return true;
            for (int sign : new int[] {-1, 1}) {
                double y = a.y - sign * tip;
                t = length == 0 ? 0 : clamp((offset - y * dy) / length);
                if (square(a.x + t * dx) + square(y + t * dy) + square(a.z + t * dz) <= square(radius))
                    return true;
            }
            return false;
        }

        private static double square(double value) {
            return value * value;
        }

        private static double clamp(double value) {
            return Math.max(0, Math.min(1, value));
        }
    }
}
