package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.Message;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.game.activity.trialavatar.TrialAvatarPlayerData;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.proto.ChatInfoOuterClass.ChatInfo;
import emu.grasscutter.net.proto.CrucibleBattleUidInfoOuterClass.CrucibleBattleUidInfo;
import emu.grasscutter.net.proto.HomeTransferReqOuterClass.HomeTransferReq;
import emu.grasscutter.net.proto.ReliquaryUpgradeRspOuterClass.ReliquaryUpgradeRsp;
import emu.grasscutter.net.proto.TryEnterHomeReqOuterClass.TryEnterHomeReq;
import emu.grasscutter.server.packet.send.PacketAddNoGachaAvatarCardNotify;
import java.util.*;
import org.junit.jupiter.api.Test;

/** Non-empty payloads for optional branches that the new-account smoke test cannot exercise. */
class NestedGameplayWireTest {
    private static UnknownFieldSet fields(Message value) throws Exception {
        return UnknownFieldSet.parseFrom(value.toByteArray());
    }

    @Test
    void systemMessagesDoNotSwapTheHintTypeAndUidList() throws Exception {
        var raw = fixture("280332020709", "120207093003");
        var hint = ChatInfo.SystemHint.parseFrom(raw);
        assertEquals(3, hint.getType());
        assertEquals(List.of(7, 9), hint.getUidListList());
        assertArrayEquals(raw, hint.toByteArray());
    }

    @Test
    void homeTeleportFlagsDistinguishTheDoorFromTheSafePoint() throws Exception {
        var door = HomeTransferReq.newBuilder().setIsTransferToMainHousePoint(true).build();
        var safe = HomeTransferReq.newBuilder().setIsTransferToSafePoint(true).build();
        assertEquals(Set.of(forVersion(50000, 2)), fields(door).asMap().keySet());
        assertEquals(Set.of(forVersion(50001, 9)), fields(safe).asMap().keySet());
        var entry = TryEnterHomeReq.newBuilder().setIsTransferToSafePoint(true).build();
        assertEquals(Set.of(forVersion(50000, 14)), fields(entry).asMap().keySet());
        var house = TryEnterHomeReq.newBuilder().setIsTransferToMainHousePoint(true).build();
        assertEquals(Set.of(forVersion(50001, 2)), fields(house).asMap().keySet());
    }

    @Test
    void crucibleParticipantsKeepTheirIdentityAndDisplayName() throws Exception {
        var record = CrucibleBattleUidInfo.newBuilder().setUid(101).setNickname("A")
                .setOnlineId("B").setIcon(7).build();
        assertArrayEquals(fixture("1a014220073201417065", "08651201411807220142"),
                record.toByteArray());
    }

    @Test
    void trialRewardsExposeTheCorrectDayStateWithoutLeakingLegacyFields() throws Exception {
        var reward = TrialAvatarPlayerData.RewardInfoItem.create(55, 821);
        var trial = TrialAvatarPlayerData.of().rewardInfoList(List.of(reward)).build();
        for (int stage = 0; stage <= 2; stage++) {
            reward.setPassedDungeon(stage > 0);
            reward.setReceivedReward(stage == 2);
            var detail = fields(trial.toProto());
            var row = UnknownFieldSet.parseFrom(detail.getField(forVersion(11, 9))
                    .getLengthDelimitedList().get(0));
            assertEquals(List.of(55L), row.getField(forVersion(14, 1)).getVarintList());
            assertEquals(List.of(821L), row.getField(forVersion(2, 11)).getVarintList());
            assertEquals(stage == 2, row.hasField(forVersion(50003, 6)));
            if (V72) {
                assertEquals(stage == 1, row.hasField(8));
                assertTrue(row.asMap().keySet().stream().noneMatch(k -> k >= 50000));
            } else assertEquals(stage > 0, row.hasField(50002));
        }
    }

    @Test
    void upgradeCarriesIndependentPreviousAndCurrentAffixLists() throws Exception {
        var reply = ReliquaryUpgradeRsp.newBuilder()
                .addOldAppendPropList(11).addCurAppendPropList(22).build();
        var raw = fields(reply);
        assertEquals(11, raw.getField(forVersion(50000, 6)).getLengthDelimitedList().get(0).byteAt(0));
        assertEquals(22, raw.getField(forVersion(50001, 5)).getLengthDelimitedList().get(0).byteAt(0));
    }

    @Test
    void avatarGrantDoesNotEmitCompatibilityFieldsToTheNewClient() throws Exception {
        var card = new GameItem();
        card.setItemId(1005);
        var packet = new PacketAddNoGachaAvatarCardNotify(10000005, ActionReason.None, card);
        var raw = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(List.of(10000005L), raw.getField(forVersion(2, 6)).getVarintList());
        assertEquals(List.of(1005L), raw.getField(forVersion(9, 13)).getVarintList());
        assertEquals(!V72, raw.hasField(50000));
    }
}
