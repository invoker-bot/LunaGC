package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.MotionInfoOuterClass.MotionInfo;
import emu.grasscutter.server.game.SceneEntryHeading;
import org.junit.jupiter.api.*;

class SceneEntryHeadingTest {
    private static final float ORIGINAL = 316.8883361816406f;
    private static final float ECHO = 316.8773498535156f;
    private AbilityTestFixture fixture;
    private EntityAvatar actor;
    private SceneEntryHeading heading;
    private MotionInfo.Builder idle;

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        actor = new EntityAvatar(fixture.scene, new Avatar() {
            @Override public Player getPlayer() { return fixture.player; }
            @Override public void save() {}
        }) {
            @Override public void initAbilities() {}
        };
        fixture.player.getTeamManager().getActiveTeam().add(actor);
        fixture.player.setEnterSceneToken(91);
        actor.getPosition().set(300, 125, -200);
        actor.getRotation().set(0, ORIGINAL, 0);
        heading = new SceneEntryHeading();
        heading.begin(actor);
        idle = MotionInfo.newBuilder().setStateValue(2).setPos(actor.getPosition().toProto());
        idle.getRotBuilder().setY(ECHO);
    }

    @AfterEach
    void close() {
        fixture.close();
    }

    private float receive(MotionInfo.Builder motion) {
        return heading.rotation(fixture.player, actor, motion.build()).getY();
    }

    @Test
    void onlyTheStationarySpawnActorCanEchoAnExactlyWrappedHeading() {
        assertEquals(ECHO, heading.rotation(fixture.player, fixture.entity, idle.build()).getY());
        assertEquals(ORIGINAL, receive(idle));
        idle.getPosBuilder().setY(124.999985f);
        assertEquals(ORIGINAL, receive(idle));
        assertEquals(ECHO, idle.getRot().getY());
        assertEquals(ORIGINAL, actor.getRotation().getY());
        fixture.player.setEnterSceneToken(92);
        assertEquals(ECHO, receive(idle));
    }

    @Test
    void theSecondObservedHeadingIsAnExactLowerFloatConversionAndOnlyTheFirstEchoIsSticky() {
        float saved = 316.8498840332031f;
        float lower = 316.8334045410156f;
        float direct = 316.8388977050781f;
        actor.getRotation().setY(saved);
        for (float first : new float[] {direct, lower}) {
            heading.begin(actor);
            idle.getRotBuilder().setY(first);
            assertEquals(saved, receive(idle));
            assertEquals(saved, receive(idle));
            // Moving by one unit from that first reported angle is a real turn.
            float next = first == lower ? direct : lower;
            idle.getRotBuilder().setY(next);
            assertEquals(next, receive(idle));
        }
        for (float genuine : new float[] {316.8443908691406f, 316.8279113769531f, Math.nextDown(lower)}) {
            heading.begin(actor);
            idle.getRotBuilder().setY(genuine);
            assertEquals(genuine, receive(idle));
        }
    }

    @Test
    void anyRealMotionOrEvenASmallerTurnEndsTheInitialEcho() {
        for (int kind = 0; kind < 6; kind++) {
            var changed = idle.clone();
            switch (kind) {
                case 0 -> changed.getPosBuilder().setZ(-199.999f);
                case 1 -> changed.getSpeedBuilder().setX(0.01f);
                case 2 -> changed.setStateValue(4);
                case 3 -> changed.getRotBuilder().setY(316.8828430175781f);
                case 4 -> changed.getRotBuilder().setZ(1);
                case 5 -> changed.getPosBuilder().setY(125.5f);
            }
            heading.begin(actor);
            assertEquals(changed.getRot().getY(), receive(changed));
            assertEquals(ECHO, receive(idle));
        }
    }

    @Test
    void arbitraryAnglesAndServerSideTurnsAreNotCorrected() {
        for (float yaw : new float[] {0, 180, 307.21f, -43.11f, Float.NaN}) {
            actor.getRotation().setY(yaw);
            heading.begin(actor);
            assertEquals(ECHO, receive(idle));
        }
        actor.getRotation().setY(ORIGINAL);
        heading.begin(actor);
        actor.getRotation().setY(90);
        assertEquals(ECHO, receive(idle));
    }
}
