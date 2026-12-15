package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import org.junit.jupiter.api.*;

class AvatarSpawnYawTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");
    private AbilityTestFixture fixture;
    private EntityAvatar actor;

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        var data = new Avatar() {
            @Override public Player getPlayer() { return fixture.player; }
            @Override public void save() {}
        };
        actor = new EntityAvatar(fixture.scene, data) {
            @Override public void initAbilities() {}
            @Override public SceneEntityInfo toProto() {
                var scene = SceneEntityInfo.newBuilder().setMotionInfo(getMotionInfo());
                injectIntMotionInfo(scene);
                return scene.build();
            }
        };
    }

    @AfterEach
    void close() {
        fixture.close();
    }

    private static float degrees(int unit) {
        float angle = unit / 32767f * 180f;
        return angle < 0 ? angle + 360 : angle;
    }

    private static float echoed(float yaw) {
        return degrees((short) (yaw / 180f * 32767f));
    }

    @Test
    void signedShortConversionReproducesTheObservedTwoIdleRejoins() {
        assertEquals(316.8773498535156f, echoed(316.8883361816406f));
        assertEquals(316.8663635253906f, echoed(316.8773498535156f));
        for (float yaw : new float[] {316.8883361816406f, 316.8773498535156f, 316.8663635253906f}) {
            actor.getRotation().set(3, yaw, -5);
            var state = actor.toProto();
            var rot = state.getMotionInfo().getRot();
            var precise = state.getIntMotionInfo().getRot();
            assertEquals(yaw, actor.getRotation().getY());
            assertEquals(3, rot.getX());
            assertEquals(-5, rot.getZ());
            assertEquals(3000, precise.getX());
            assertEquals(-5000, precise.getZ());
            assertEquals(V72 ? yaw : echoed(yaw), echoed(rot.getY()));
            assertEquals(Math.round(rot.getY() * 1000), precise.getY());
            if (V72) assertEquals(yaw, echoed(precise.getY() / 1000f));
            else assertEquals(yaw, rot.getY());
        }
    }

    @Test
    void everyRepresentableHeadingSurvivesBothMotionFormats() {
        for (int tick = -32767; tick <= 32767; tick++) {
            float yaw = degrees(tick);
            actor.getRotation().setY(yaw);
            var state = actor.toProto();
            float wire = state.getMotionInfo().getRot().getY();
            int milli = state.getIntMotionInfo().getRot().getY();
            if (V72) {
                assertEquals(yaw, echoed(wire));
                assertEquals(yaw, echoed(milli / 1000f));
            } else {
                assertEquals(yaw, wire);
                assertEquals(Math.round(yaw * 1000), milli);
            }
        }
    }

    @Test
    void encodingNeverSwallowsPlayerRotationOrChangesPlayerPosition() {
        for (float yaw : new float[] {0, 0.01f, 180, 180.01f, 270, 307, 359.999f, -22.75f}) {
            actor.move(new Position(15, 30, 45), new Position(0, yaw, 0));
            var motion = actor.toProto().getMotionInfo();
            assertEquals(yaw, fixture.player.getRotation().getY());
            assertEquals(new Position(15, 30, 45).toProto(), motion.getPos());
            var transmitted = motion.getRot().getY();
            assertEquals(0, Math.IEEEremainder(transmitted - yaw, 360), 0.0011);
            if (V72) assertTrue(Math.abs(transmitted) <= 180);
            else assertEquals(yaw, transmitted);
        }
    }
}
