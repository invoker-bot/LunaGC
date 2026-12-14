package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.proto.AvatarFightPropNotifyOuterClass.AvatarFightPropNotify;
import emu.grasscutter.net.proto.AvatarPropNotifyOuterClass.AvatarPropNotify;
import emu.grasscutter.net.proto.AvatarTeamUpdateNotifyOuterClass.AvatarTeamUpdateNotify;
import emu.grasscutter.net.proto.ClientAbilityInitFinishNotifyOuterClass.ClientAbilityInitFinishNotify;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.EntityFightPropUpdateNotifyOuterClass.EntityFightPropUpdateNotify;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.SceneEntityMoveNotifyOuterClass.SceneEntityMoveNotify;
import emu.grasscutter.net.proto.UnionCmdNotifyOuterClass.UnionCmdNotify;
import emu.grasscutter.net.proto._EntityIntMotionInfoOuterClass._EntityIntMotionInfo;
import emu.grasscutter.server.packet.recv.HandlerClientAbilityInitFinishNotify;
import emu.grasscutter.server.packet.recv.HandlerCombatInvocationsNotify;
import emu.grasscutter.server.packet.recv.HandlerUnionCmdNotify;
import org.junit.jupiter.api.Test;

class AvatarSceneProtocolTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");

    @Test
    void spawnAndMovementPublishTheIntegerTransformAtTheClientTags() throws Exception {
        var transform = _EntityIntMotionInfo.newBuilder().setEntityId(123);
        var entity = SceneEntityInfo.newBuilder().setIntMotionInfo(transform).build();
        var move = SceneEntityMoveNotify.newBuilder().setIntMotionInfo(transform).build();
        assertAll(
                () -> assertTrue(UnknownFieldSet.parseFrom(entity.toByteArray()).hasField(25)),
                () -> assertTrue(UnknownFieldSet.parseFrom(move.toByteArray()).hasField(V72 ? 8 : 2)));
    }

    @Test
    void teamAndPropertyUpdatesAreRoutableAndUseTheSameIdentitiesAsTheSnapshot() throws Exception {
        assumeTrue(V72);
        assertAll(
                () -> assertEquals(29481, PacketOpcodes.AvatarTeamUpdateNotify),
                () -> assertEquals(15, AvatarTeamUpdateNotify.AVATAR_TEAM_MAP_FIELD_NUMBER),
                () -> assertEquals(561, PacketOpcodes.AvatarPropNotify),
                () -> assertEquals(5, AvatarPropNotify.AVATAR_GUID_FIELD_NUMBER),
                () -> assertEquals(3, AvatarPropNotify.PROP_MAP_FIELD_NUMBER),
                () -> assertEquals(1629, PacketOpcodes.AvatarFightPropNotify),
                () -> assertEquals(2, AvatarFightPropNotify.AVATAR_GUID_FIELD_NUMBER),
                () -> assertEquals(10, AvatarFightPropNotify.FIGHT_PROP_MAP_FIELD_NUMBER),
                () -> assertEquals(23211, PacketOpcodes.EntityFightPropUpdateNotify),
                () -> assertEquals(5, EntityFightPropUpdateNotify.ENTITY_ID_FIELD_NUMBER),
                () -> assertEquals(7, EntityFightPropUpdateNotify.FIGHT_PROP_MAP_FIELD_NUMBER));
    }

    @Test
    void decodesIndependent72ClientAbilityAndBatchedMovementFixtures() throws Exception {
        assumeTrue(V72);
        // Field 7 is the entity ID, field 9 contains an invocation with a field-5 head.
        var init = ClientAbilityInitFinishNotify.parseFrom(
                new byte[] {0x38, 42, 0x4a, 6, 0x38, 42, 0x2a, 2, 0x70, 8});
        assertEquals(20121, HandlerClientAbilityInitFinishNotify.class.getAnnotation(Opcodes.class).value());
        assertEquals(42, init.getEntityId());
        assertEquals(42, init.getInvokes(0).getEntityId());
        assertEquals(8, init.getInvokes(0).getHead().getInstancedAbilityId());

        // UnionCmdNotify -> UnionCmd(5791) -> CombatInvocationsNotify -> ENTITY_MOVE.
        var batch = UnionCmdNotify.parseFrom(new byte[] {
            0x62, 13, 0x10, (byte) 0x9f, 0x2d, 0x72, 8, 0x72, 6, 0x30, 7, 0x42, 2, 8, 42
        });
        assertEquals(24007, HandlerUnionCmdNotify.class.getAnnotation(Opcodes.class).value());
        var cmd = batch.getCmdList(0);
        assertEquals(5791, cmd.getMessageId());
        assertEquals(cmd.getMessageId(), HandlerCombatInvocationsNotify.class.getAnnotation(Opcodes.class).value());
        var move = CombatInvocationsNotify.parseFrom(cmd.getBody()).getInvokeList(0);
        assertEquals(7, move.getArgumentTypeValue());
        assertArrayEquals(new byte[] {8, 42}, move.getCombatData().toByteArray());
    }
}
