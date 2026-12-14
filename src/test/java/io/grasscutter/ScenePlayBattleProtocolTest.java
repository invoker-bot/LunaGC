package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.ExhibitionDisplayInfoOuterClass.ExhibitionDisplayInfo;
import emu.grasscutter.net.proto.ScenePlayBattleInfoListNotifyOuterClass.ScenePlayBattleInfoListNotify;
import emu.grasscutter.net.proto.ScenePlayBattleInfoNotifyOuterClass.ScenePlayBattleInfoNotify;
import emu.grasscutter.net.proto.ScenePlayBattleInfoOuterClass.ScenePlayBattleInfo;
import emu.grasscutter.net.proto.ScenePlayBattleInterruptNotifyOuterClass.ScenePlayBattleInterruptNotify;
import emu.grasscutter.net.proto.ScenePlayBattleResultNotifyOuterClass.ScenePlayBattleResultNotify;
import emu.grasscutter.net.proto.ScenePlayBattleUidOpNotifyOuterClass.ScenePlayBattleUidOpNotify;
import emu.grasscutter.server.packet.send.PacketScenePlayBattle;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.util.*;

/** Independent fixtures from the 7.1 readers and the 7.2 OSREL schema. */
class ScenePlayBattleProtocolTest {
    private static final boolean V72 = BuildConfig.VERSION.equals("7.2.0");

    private static int tag(int legacy, int current) {
        return V72 ? current : legacy;
    }

    interface Writer {
        void write(CodedOutputStream stream) throws Exception;
    }

    private static byte[] bytes(Writer writer) throws Exception {
        var output = new ByteArrayOutputStream();
        var stream = CodedOutputStream.newInstance(output);
        writer.write(stream);
        stream.flush();
        return output.toByteArray();
    }

    private static byte[] info(boolean packed) throws Exception {
        return bytes(
                wire -> {
                    wire.writeUInt32(tag(2, 13), 1);
                    wire.writeUInt32(tag(3, 6), 1750);
                    wire.writeUInt32(tag(5, 1), 600);
                    wire.writeUInt32(tag(7, 10), 37);
                    wire.writeUInt32(tag(9, 8), 203);
                    wire.writeUInt32(tag(10, 14), 1_791_700_010);
                    wire.writeUInt32(tag(11, 5), 5);
                    wire.writeUInt32(tag(12, 4), 2);
                    wire.writeUInt32(tag(13, 12), 1_791_700_000);
                    if (packed)
                        wire.writeByteArray(
                                tag(15, 11),
                                bytes(
                                        values -> {
                                            for (int value : List.of(0, 1500, 3000, 4500, 6500))
                                                values.writeUInt32NoTag(value);
                                        }));
                    else
                        for (int value : List.of(0, 1500, 3000, 4500, 6500))
                            wire.writeUInt32(tag(15, 11), value);
                });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nativeInfoReaderAcceptsPackedAndUnpackedThresholds(boolean packed) throws Exception {
        var result = ScenePlayBattleInfo.parseFrom(info(packed));
        assertEquals(1, result.getType());
        assertEquals(1750, result.getProgress());
        assertEquals(600, result.getDuration());
        assertEquals(37, result.getPlayId());
        assertEquals(203, result.getMode());
        assertEquals(1_791_700_010, result.getStartTime());
        assertEquals(5, result.getState());
        assertEquals(2, result.getPlayType());
        assertEquals(1_791_700_000, result.getPrepareEndTime());
        assertEquals(List.of(0, 1500, 3000, 4500, 6500), result.getProgressStageListList());
        assertEquals(UnknownFieldSet.getDefaultInstance(), result.getUnknownFields());
        assertEquals(10, result.getDescriptorForType().getFields().size());
    }

    @Test
    void infoContainersUseTheirVersionedNestedTags() throws Exception {
        var single =
                ScenePlayBattleInfoNotify.parseFrom(bytes(w -> w.writeByteArray(tag(2, 11), info(true))));
        var multiple =
                ScenePlayBattleInfoListNotify.parseFrom(
                        bytes(w -> w.writeByteArray(tag(4, 11), info(true))));
        assertEquals(single.getBattleInfo(), multiple.getBattleInfoList(0));
        assertEquals(UnknownFieldSet.getDefaultInstance(), single.getUnknownFields());
        assertEquals(UnknownFieldSet.getDefaultInstance(), multiple.getUnknownFields());
    }

    @Test
    void interruptRetainsTheInterruptedState() throws Exception {
        var message =
                ScenePlayBattleInterruptNotify.parseFrom(
                        bytes(
                                w -> {
                                    w.writeUInt32(tag(1, 14), 4);
                                    w.writeUInt32(6, 2);
                                    w.writeUInt32(tag(13, 5), 37);
                                }));
        assertEquals(4, message.getInterruptState());
        assertEquals(2, message.getPlayType());
        assertEquals(37, message.getPlayId());
        assertEquals(UnknownFieldSet.getDefaultInstance(), message.getUnknownFields());
    }

    @Test
    void uidOperationPreservesAllThreeArraysAndAllScalars() throws Exception {
        var message =
                ScenePlayBattleUidOpNotify.parseFrom(
                        bytes(
                                w -> {
                                    w.writeUInt32(tag(1, 9), 10001);
                                    w.writeUInt32(tag(1, 9), 10002);
                                    w.writeUInt32(3, 30);
                                    w.writeUInt32(tag(4, 14), 0x04000001);
                                    w.writeUInt32(tag(7, 5), 17);
                                    w.writeUInt32(tag(7, 5), 0);
                                    w.writeUInt32(tag(8, 13), 37);
                                    w.writeUInt32(tag(9, 7), 6);
                                    w.writeUInt32(10, 2);
                                    w.writeUInt32(tag(11, 2), 42);
                                    w.writeString(tag(12, 6), "random_buff_aster");
                                    w.writeUInt32(tag(14, 1), 9);
                                }));
        assertEquals(List.of(10001, 10002), message.getUidListList());
        assertEquals(List.of(17, 0), message.getParamListList());
        assertEquals(List.of(42), message.getParamTargetListList());
        assertEquals(30, message.getParamDuration());
        assertEquals(0x04000001, message.getEntityId());
        assertEquals(37, message.getPlayId());
        assertEquals(6, message.getOp());
        assertEquals(2, message.getPlayType());
        assertEquals(9, message.getParamIndex());
        assertEquals("random_buff_aster", message.getParamStr());
        assertEquals(UnknownFieldSet.getDefaultInstance(), message.getUnknownFields());
    }

    @Test
    void settlementDoesNotSwapRewardsAndPlayerProfiles() throws Exception {
        var player =
                bytes(
                        w -> {
                            w.writeString(tag(2, 11), "platform-id");
                            w.writeString(tag(3, 5), "Traveler");
                            w.writeByteArray(
                                    tag(4, 7),
                                    bytes(
                                            card -> {
                                                card.writeUInt32(tag(1, 3), 25);
                                                card.writeUInt32(2, 8);
                                                card.writeUInt32(tag(3, 1), 6001);
                                            }));
                            if (!V72) w.writeUInt32(5, 10000073);
                            w.writeUInt32(tag(8, 9), 10001);
                            w.writeInt64(tag(9, 4), -7);
                            if (!V72) w.writeUInt32(10, 9001);
                            w.writeByteArray(
                                    tag(13, 14),
                                    bytes(
                                            p -> {
                                                p.writeUInt32(tag(2, 1), 10000073);
                                                p.writeUInt32(tag(4, 2), 207301);
                                            }));
                        });
        var reward =
                bytes(
                        w -> {
                            w.writeByteArray(
                                    tag(1, 2),
                                    bytes(
                                            item -> {
                                                item.writeUInt32(1, 110);
                                                item.writeUInt32(2, 50);
                                            }));
                            w.writeUInt32(tag(10, 5), 10002);
                        });
        var message =
                ScenePlayBattleResultNotify.parseFrom(
                        bytes(
                                w -> {
                                    w.writeUInt32(tag(1, 14), 37);
                                    w.writeBool(tag(4, 13), true);
                                    w.writeUInt32(tag(5, 2), 512);
                                    w.writeByteArray(tag(8, 3), reward);
                                    w.writeByteArray(tag(9, 4), player);
                                    w.writeUInt32(tag(13, 6), 2);
                                }));
        assertEquals(37, message.getPlayId());
        assertEquals(2, message.getPlayType());
        assertTrue(message.getIsWin());
        assertEquals(512, message.getCostTime());
        var p = message.getSettlePlayerInfoList(0);
        assertEquals(10001, p.getUid());
        assertEquals("Traveler", p.getNickname());
        assertEquals("platform-id", p.getOnlineId());
        assertEquals(-7, p.getParam());
        assertEquals(V72 ? 0 : 9001, p.getStatisticId());
        assertEquals(V72 ? 0 : 10000073, p.getHeadImage());
        assertEquals(10000073, p.getProfilePicture().getAvatarId());
        assertEquals(207301, p.getProfilePicture().getCostumeId());
        assertEquals(6001, p.getCardList(0).getId());
        assertEquals(8, p.getCardList(0).getParam());
        assertEquals(25, p.getCardList(0).getDetailParam());
        var r = message.getSettleRewardInfoList(0);
        assertEquals(10002, r.getUid());
        assertEquals(110, r.getRewardItemList(0).getItemId());
        assertEquals(50, r.getRewardItemList(0).getCount());
        for (var m :
                List.of(
                        message,
                        p,
                        r,
                        p.getCardList(0),
                        p.getProfilePicture(),
                        r.getRewardItemList(0)))
            assertEquals(UnknownFieldSet.getDefaultInstance(), m.getUnknownFields());
    }

    @Test
    void resultFactorySendsOnlyResolvedPortraitFieldsAndDoesNotChangeTheSource() throws Exception {
        var result = ScenePlayBattleResultNotify.newBuilder();
        var player = result.addSettlePlayerInfoListBuilder().setUid(10001)
                .setHeadImage(10000073).setStatisticId(9001);
        player.getProfilePictureBuilder().setAvatarId(10000073);
        var source = result.build();
        var bytes = PacketScenePlayBattle.result(source).getData();
        var raw = UnknownFieldSet.parseFrom(bytes);
        assertEquals(Set.of(tag(9, 4)), raw.asMap().keySet());
        var member = UnknownFieldSet.parseFrom(raw.getField(tag(9, 4)).getLengthDelimitedList().get(0));
        assertEquals(V72 ? Set.of(9, 14) : Set.of(5, 8, 10, 13), member.asMap().keySet());
        assertEquals(9001, source.getSettlePlayerInfoList(0).getStatisticId());
        assertEquals(10000073, source.getSettlePlayerInfoList(0).getHeadImage());
    }

    @Test
    void exhibitionCardKeepsIdAndDetailDistinct() throws Exception {
        var message =
                ExhibitionDisplayInfo.newBuilder()
                        .setId(6001)
                        .setParam(8)
                        .setDetailParam(25)
                        .build();
        var raw = UnknownFieldSet.parseFrom(message.toByteArray());
        assertEquals(List.of(25L), raw.getField(tag(1, 3)).getVarintList());
        assertEquals(List.of(8L), raw.getField(2).getVarintList());
        assertEquals(List.of(6001L), raw.getField(tag(3, 1)).getVarintList());
    }

    @Test
    void packetFactoriesUseVerifiedCommandsAndOuterFields() throws Exception {
        assertEquals(V72 ? 20247 : 2762, PacketOpcodes.ScenePlayBattleInfoNotify);
        assertEquals(V72 ? 3762 : 20153, PacketOpcodes.ScenePlayBattleInfoListNotify);
        assertEquals(V72 ? 20012 : 20684, PacketOpcodes.ScenePlayBattleInterruptNotify);
        assertEquals(V72 ? 23897 : 8678, PacketOpcodes.ScenePlayBattleResultNotify);
        assertEquals(V72 ? 21921 : 6526, PacketOpcodes.ScenePlayBattleUidOpNotify);
        var info = ScenePlayBattleInfo.parseFrom(info(true));
        assertEquals(V72 ? 20247 : 2762, PacketScenePlayBattle.info(info).getOpcode());
        assertEquals(
                Set.of(tag(2, 11)),
                UnknownFieldSet.parseFrom(PacketScenePlayBattle.info(info).getData())
                        .asMap()
                        .keySet());
        assertEquals(V72 ? 3762 : 20153, PacketScenePlayBattle.list(List.of(info)).getOpcode());
        assertEquals(
                Set.of(tag(4, 11)),
                UnknownFieldSet.parseFrom(PacketScenePlayBattle.list(List.of(info)).getData())
                        .asMap()
                        .keySet());
        assertEquals(V72 ? 20012 : 20684, PacketScenePlayBattle.interrupt(2, 2, 4).getOpcode());
        assertEquals(
                V72 ? 23897 : 8678,
                PacketScenePlayBattle.result(ScenePlayBattleResultNotify.getDefaultInstance())
                        .getOpcode());
        assertEquals(
                V72 ? 21921 : 6526,
                PacketScenePlayBattle.uidOp(ScenePlayBattleUidOpNotify.getDefaultInstance())
                        .getOpcode());
    }
}
