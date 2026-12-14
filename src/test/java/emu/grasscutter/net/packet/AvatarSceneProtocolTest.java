package emu.grasscutter.net.packet;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.AvatarFightPropNotifyOuterClass.AvatarFightPropNotify;
import emu.grasscutter.net.proto.AvatarPropNotifyOuterClass.AvatarPropNotify;
import emu.grasscutter.net.proto.AvatarTeamUpdateNotifyOuterClass.AvatarTeamUpdateNotify;
import emu.grasscutter.net.proto.AvatarWeaponSkinOuterClass.AvatarWeaponSkin;
import emu.grasscutter.net.proto.AvatarWeaponSkinDataNotifyOuterClass.AvatarWeaponSkinDataNotify;
import emu.grasscutter.net.proto.ClientAbilityInitFinishNotifyOuterClass.ClientAbilityInitFinishNotify;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.EntityFightPropUpdateNotifyOuterClass.EntityFightPropUpdateNotify;
import emu.grasscutter.net.proto.GetPlayerSocialDetailRspOuterClass.GetPlayerSocialDetailRsp;
import emu.grasscutter.net.proto.PlayerEnterSceneNotifyOuterClass.PlayerEnterSceneNotify;
import emu.grasscutter.net.proto.PlayerWorldLocationInfoOuterClass.PlayerWorldLocationInfo;
import emu.grasscutter.net.proto.ProfilePictureOuterClass.ProfilePicture;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.SceneEntityMoveNotifyOuterClass.SceneEntityMoveNotify;
import emu.grasscutter.net.proto.ShortAbilityHashPairOuterClass.ShortAbilityHashPair;
import emu.grasscutter.net.proto.UnionCmdNotifyOuterClass.UnionCmdNotify;
import emu.grasscutter.net.proto.VehicleLocationInfoOuterClass.VehicleLocationInfo;
import emu.grasscutter.net.proto._EntityIntMotionInfoOuterClass._EntityIntMotionInfo;
import emu.grasscutter.server.packet.recv.HandlerClientAbilityInitFinishNotify;
import emu.grasscutter.server.packet.recv.HandlerCombatInvocationsNotify;
import emu.grasscutter.server.packet.recv.HandlerUnionCmdNotify;
import emu.grasscutter.server.packet.send.PacketPlayerEnterSceneNotify;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AvatarSceneProtocolTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");

    @Test
    void worldAndVehiclePositionsUseTheirNested72Fields() {
        assumeTrue(V72);
        assertAll(
                () -> assertEquals(3, PlayerWorldLocationInfo.SCENE_ID_FIELD_NUMBER),
                () -> assertEquals(13, PlayerWorldLocationInfo.PLAYER_LOC_FIELD_NUMBER),
                () -> assertEquals(1, VehicleLocationInfo.OWNER_UID_FIELD_NUMBER),
                () -> assertEquals(5, VehicleLocationInfo.CUR_HP_FIELD_NUMBER),
                () -> assertEquals(6, VehicleLocationInfo.ENTITY_ID_FIELD_NUMBER),
                () -> assertEquals(8, VehicleLocationInfo.POS_FIELD_NUMBER),
                () -> assertEquals(9, VehicleLocationInfo.MAX_HP_FIELD_NUMBER),
                () -> assertEquals(11, VehicleLocationInfo.UID_LIST_FIELD_NUMBER),
                () -> assertEquals(13, VehicleLocationInfo.GADGET_ID_FIELD_NUMBER),
                () -> assertEquals(15, VehicleLocationInfo.ROT_FIELD_NUMBER));
    }

    @Test
    void loginShortAbilityHashesKeepFixedWidth() throws Exception {
        assumeTrue(V72);
        var pair = ShortAbilityHashPair.newBuilder()
                .setAbilityNameHash(123).setAbilityConfigHash(-456).build();
        var fields = UnknownFieldSet.parseFrom(pair.toByteArray());
        assertEquals(List.of(123), fields.getField(15).getFixed32List());
        assertEquals(List.of(-456), fields.getField(13).getFixed32List());
    }

    @Test
    void sceneEntryKeepsOnlyTheCurrentScenesTags() throws Exception {
        assumeTrue(V72);
        Grasscutter.getConfig();
        var player = new Player();
        player.getSceneTags().put(3, Set.of(102));
        player.getSceneTags().put(10, Set.of(777));
        var payload = new PacketPlayerEnterSceneNotify(player).getData();
        assertEquals(List.of(102), PlayerEnterSceneNotify.parseFrom(payload).getSceneTagIdListList());
        assertTrue(UnknownFieldSet.parseFrom(payload).hasField(13));
    }

    @Test
    void sceneProfileAndAppearanceUse72IdentityFields() throws Exception {
        assumeTrue(V72);
        var icon = ProfilePicture.newBuilder().setAvatarId(10000007).setCostumeId(17).build();
        var picture = UnknownFieldSet.parseFrom(icon.toByteArray());
        assertEquals(10000007L, picture.getField(1).getVarintList().get(0));
        assertEquals(17L, picture.getField(2).getVarintList().get(0));
        assertEquals(533, PacketOpcodes.GetPlayerSocialDetailReq);
        assertEquals(9233, PacketOpcodes.GetPlayerSocialDetailRsp);
        assertEquals(2, GetPlayerSocialDetailRsp.DETAIL_DATA_FIELD_NUMBER);
        assertEquals(27330, PacketOpcodes.AvatarSelectionDataNotify);
        assertEquals(26932, PacketOpcodes.AvatarWeaponSkinDataNotify);
        var skins = AvatarWeaponSkinDataNotify.newBuilder().addWeaponSkinIdList(11)
                .addWeaponSkinList(AvatarWeaponSkin.newBuilder().setWeaponSkinId(11).addAvatarGuidList(29))
                .build();
        var skinFields = UnknownFieldSet.parseFrom(skins.toByteArray());
        assertTrue(skinFields.hasField(14));
        var record = UnknownFieldSet.parseFrom(skinFields.getField(2).getLengthDelimitedList().get(0));
        assertEquals(11L, record.getField(10).getVarintList().get(0));
        assertTrue(record.hasField(3));
    }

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
