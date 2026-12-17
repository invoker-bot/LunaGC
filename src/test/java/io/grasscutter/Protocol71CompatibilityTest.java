package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.protobuf.CodedOutputStream;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.game.dailytask.DailyTaskProto;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AbilityMetaUpdateMoonOvergrowValueOuterClass.AbilityMetaUpdateMoonOvergrowValue;
import emu.grasscutter.net.proto.DoGachaRspOuterClass.DoGachaRsp;
import emu.grasscutter.net.proto.DailyTaskDataNotifyOuterClass.DailyTaskDataNotify;
import emu.grasscutter.net.proto.GetPlayerTokenReqOuterClass.GetPlayerTokenReq;
import emu.grasscutter.net.proto.GetPlayerTokenRspOuterClass.GetPlayerTokenRsp;
import emu.grasscutter.net.proto.PingReqOuterClass.PingReq;
import emu.grasscutter.net.proto.WorldOwnerDailyTaskNotifyOuterClass.WorldOwnerDailyTaskNotify;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pins both versions of the wire numbers used by login, heartbeat, scene entry, and changed responses. */
public final class Protocol71CompatibilityTest {
    @Test
    public void loginAndSceneOpcodesMatchSelectedClient() {
        assertEquals(forVersion(23252, 24604), PacketOpcodes.GetPlayerTokenReq);
        assertEquals(forVersion(3713, 27808), PacketOpcodes.GetPlayerTokenRsp);
        assertEquals(forVersion(9282, 23172), PacketOpcodes.PlayerLoginReq);
        assertEquals(forVersion(9582, 27748), PacketOpcodes.PlayerEnterSceneNotify);
        assertEquals(forVersion(21608, 5046), PacketOpcodes.EnterSceneReadyReq);
        assertTrue(PacketOpcodes.AddCustomTeamReq < 0);
        assertTrue(PacketOpcodes.UnnamedOpcode2819 < 0);
    }

    @Test
    public void tokenRequestParsesNativeWireFields() throws Exception {
        var output = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(output);
        wire.writeString(forVersion(10, 9), "10008");
        wire.writeString(forVersion(8, 2), "token-71");
        wire.writeUInt32(forVersion(1811, 1184), 5);
        wire.writeString(forVersion(651, 623), "encrypted-client-seed");
        wire.writeString(forVersion(1299, 1300), forVersion("OSRELWin7.1.0", "OSRELWin7.2.0"));
        wire.flush();

        var request = GetPlayerTokenReq.parseFrom(output.toByteArray());
        assertEquals("10008", request.getAccountUid());
        assertEquals("token-71", request.getAccountToken());
        assertEquals(5, request.getKeyId());
        assertEquals("encrypted-client-seed", request.getClientRandKey());
        assertEquals(forVersion("OSRELWin7.1.0", "OSRELWin7.2.0"), request.getClientVersion());
    }

    @Test
    public void heartbeatParsesNativeWireFields() throws Exception {
        var output = new ByteArrayOutputStream();
        var wire = CodedOutputStream.newInstance(output);
        wire.writeUInt32(forVersion(7, 13), 1786577216);
        wire.writeUInt32(forVersion(12, 14), 60);
        wire.flush();

        var request = PingReq.parseFrom(output.toByteArray());
        assertEquals(1786577216, request.getClientTime());
        assertEquals(60, request.getSeq());
    }

    @Test
    public void changedResponsesSerializeSelectedFields() throws Exception {
        var token = GetPlayerTokenRsp.newBuilder().setClientVersion(forVersion("OSRELWin7.1.0", "OSRELWin7.2.0")).build();
        assertTrue(UnknownFieldSet.parseFrom(token.toByteArray()).hasField(forVersion(1856, 1745)));
        assertFalse(UnknownFieldSet.parseFrom(token.toByteArray()).hasField(1840));

        var gacha = DoGachaRsp.newBuilder().setIsCapturingRadiance(true).build();
        assertTrue(UnknownFieldSet.parseFrom(gacha.toByteArray()).hasField(forVersion(286, 462)));

        var overgrow = AbilityMetaUpdateMoonOvergrowValue.newBuilder().setValue(1.5f).build();
        assertTrue(UnknownFieldSet.parseFrom(overgrow.toByteArray()).hasField(forVersion(6, 11)));
    }

    @Test
    public void dailyTaskNotifiesUseSelectedSchema() throws Exception {
        var board = DailyTaskDataNotify.parseFrom(DailyTaskProto.dataNotify(3, 100, true));
        assertEquals(3, board.getFinishedNum());
        assertEquals(100, board.getScoreRewardId());
        assertTrue(board.getIsTakenScoreReward());

        var owner = WorldOwnerDailyTaskNotify.parseFrom(
                DailyTaskProto.worldOwnerNotify(List.of(), 2, 3));
        assertEquals(2, owner.getFilterCityId());
        assertEquals(3, owner.getFinishedDailyTaskNum());
    }
}
