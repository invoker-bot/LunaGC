package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.CompoundData;
import emu.grasscutter.data.excels.CookRecipeData;
import emu.grasscutter.game.managers.cooking.*;
import emu.grasscutter.game.managers.forging.ActiveForgeData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.CombineDataNotifyOuterClass.CombineDataNotify;
import emu.grasscutter.net.proto.CompoundDataNotifyOuterClass.CompoundDataNotify;
import emu.grasscutter.net.proto.CookDataNotifyOuterClass.CookDataNotify;
import emu.grasscutter.net.proto.ForgeDataNotifyOuterClass.ForgeDataNotify;
import emu.grasscutter.net.proto.ForgeGetQueueDataRspOuterClass.ForgeGetQueueDataRsp;
import emu.grasscutter.net.proto.GetCompoundDataRspOuterClass.GetCompoundDataRsp;
import emu.grasscutter.net.proto.PlayerCookArgsReqOuterClass.PlayerCookArgsReq;
import emu.grasscutter.net.proto.PlayerCookArgsRspOuterClass.PlayerCookArgsRsp;
import emu.grasscutter.server.packet.recv.*;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import java.util.*;
import org.junit.jupiter.api.*;

class CraftingSnapshot72Test extends QuestTestFixture {
    private Map<Integer, CompoundData> previous;
    private Map<Integer, CookRecipeData> recipes;

    @BeforeEach
    void setupTables() {
        player.getSession().setPlayer(player);
        previous = new HashMap<>(GameData.getCompoundDataMap());
        recipes = new HashMap<>(GameData.getCookRecipeDataMap());
        GameData.getCompoundDataMap().clear();
        GameData.getCookRecipeDataMap().clear();
        CookingCompoundManager.initialize();
        CookingManager.initialize();
        player.packets.clear();
    }

    @AfterEach
    void restoreTables() {
        if (previous == null) return;
        GameData.getCompoundDataMap().clear();
        GameData.getCompoundDataMap().putAll(previous);
        GameData.getCookRecipeDataMap().clear();
        GameData.getCookRecipeDataMap().putAll(recipes);
        CookingCompoundManager.initialize();
        CookingManager.initialize();
    }

    private byte[] last(int opcode) {
        var packet = player.packets.get(player.packets.size() - 1);
        assertEquals(opcode, packet.getOpcode());
        return packet.getData();
    }

    @Test
    void compoundManagerCreatedBeforeResourcesRefreshesDefaultsAtLoginAndOnRequest() throws Exception {
        var manager = new CookingCompoundManager(player);
        replaceField(Player.class, player, "cookingCompoundManager", manager);
        GameData.getCompoundDataMap().put(1001, gson.fromJson(
                "{id:1001,groupID:1,isDefaultUnlocked:true,costTime:60,queueSize:10}", CompoundData.class));
        GameData.getCompoundDataMap().put(1002, gson.fromJson(
                "{id:1002,groupID:2,isDefaultUnlocked:false,costTime:60,queueSize:10}", CompoundData.class));
        GameData.getCompoundDataMap().put(1003, gson.fromJson(
                "{id:1003,groupID:3,isDefaultUnlocked:false,costTime:60,queueSize:10}", CompoundData.class));
        int start = Utils.getCurrentSeconds() - 90;
        var queue = new ActiveCookCompoundData(1001, 60, 4, start);
        player.getActiveCookCompounds().put(1001, queue);
        manager.onPlayerLogin();
        var login = CompoundDataNotify.parseFrom(last(PacketOpcodes.CompoundDataNotify));
        assertEquals(Set.of(1001, 1003), new HashSet<>(login.getUnlockCompoundListList()));
        new HandlerGetCompoundDataReq().handle(player.getSession(), new byte[0], new byte[0]);
        var response = GetCompoundDataRsp.parseFrom(last(PacketOpcodes.GetCompoundDataRsp));
        assertEquals(login.getUnlockCompoundListList(), response.getUnlockCompoundListList());
        assertEquals(login.getCompoundQueDataListList(), response.getCompoundQueDataListList());
        var data = response.getCompoundQueDataList(0);
        assertEquals(1, data.getOutputCount());
        assertEquals(3, data.getWaitCount());
        assertEquals(start + 120, data.getOutputTime());
        assertSame(queue, player.getActiveCookCompounds().get(1001));
        assertEquals(4, queue.getTotalCount());
    }

    @Test
    void malformedQueuesStayAtZeroWithoutTruncatingValidUnsignedTimes() {
        var corrupt = new ActiveCookCompoundData(1001, -1, 2, 100);
        assertEquals(0, corrupt.getOutputTime(100));
        var future = new ActiveCookCompoundData(1001, 200, 2, Integer.MAX_VALUE - 30);
        assertEquals((long) Integer.MAX_VALUE + 170,
                Integer.toUnsignedLong(future.getOutputTime(Integer.MAX_VALUE - 1)));
        var negative = new ActiveCookCompoundData(1001, 60, -3, 10);
        assertEquals(0, negative.getWaitCount(15));
        assertEquals(0, negative.getOutputCount(15));
    }

    private static ActiveForgeData forge(int start) {
        var active = new ActiveForgeData();
        active.setStartTime(start);
        active.setForgeTime(60);
        active.setCount(4);
        active.setAvatarId(10000007);
        active.setForgeId(11001);
        return active;
    }

    @Test
    void badLegacyQueueRowsNeverShiftTheRemainingSlotsOrBreakLogin() throws Exception {
        int start = Utils.getCurrentSeconds() - 90;
        var queue = forge(start);
        player.getActiveForges().add(null);
        player.getActiveForges().add(queue);
        player.getActiveForges().add(new ActiveForgeData());
        player.getForgingManager().sendForgeDataNotify();
        var login = ForgeDataNotify.parseFrom(last(PacketOpcodes.ForgeDataNotify));
        assertEquals(Set.of(2), login.getForgeQueueMapMap().keySet());
        new HandlerForgeGetQueueDataReq().handle(player.getSession(), new byte[0], new byte[0]);
        var response = ForgeGetQueueDataRsp.parseFrom(last(PacketOpcodes.ForgeGetQueueDataRsp));
        assertEquals(login.getForgeQueueMapMap(), response.getForgeQueueMapMap());
        assertEquals(4, response.getMaxQueueNum());
        var data = response.getForgeQueueMapOrThrow(2);
        assertEquals(2, data.getQueueId());
        assertEquals(11001, data.getForgeId());
        assertEquals(1, data.getFinishCount());
        assertEquals(3, data.getUnfinishCount());
        assertEquals(start + 120, data.getNextFinishTimestamp());
        assertEquals(start + 240, data.getTotalFinishTimestamp());
        assertEquals(3, player.getActiveForges().size());
        assertSame(queue, player.getActiveForges().get(1));
    }

    @Test
    void onePeriodicUpdateSettlesAllChangedJobsAndIgnoresNullRows() {
        int start = Utils.getCurrentSeconds() - 90;
        var active = player.getActiveForges();
        active.add(forge(start));
        active.add(forge(start));
        player.getForgingManager().sendPlayerForgingUpdate();
        assertEquals(1, player.packets.size());
        assertEquals(PacketOpcodes.ForgeQueueDataNotify, player.packets.get(0).getOpcode());
        player.getForgingManager().sendPlayerForgingUpdate();
        assertEquals(1, player.packets.size(), "one snapshot already reported both jobs");
        active.add(0, null);
        player.getForgingManager().sendPlayerForgingUpdate();
        assertEquals(3, active.size());
    }

    @Test
    void loginRecipeProficiencyIsBoundedAndInvalidQteValuesAreNotSent() throws Exception {
        var recipe = gson.fromJson("{id:1001,maxProficiency:5,isDefaultUnlocked:true,qteParam:'Infinity,0.4'}",
                CookRecipeData.class);
        GameData.getCookRecipeDataMap().put(1001, recipe);
        player.getUnlockedRecipies().put(1001, 99);
        player.getUnlockedRecipies().put(1002, -7);
        player.getCookingManager().sendCookDataNotify();
        var login = CookDataNotify.parseFrom(last(PacketOpcodes.CookDataNotify));
        assertEquals(1, login.getRecipeDataListCount());
        assertEquals(5, login.getRecipeDataList(0).getProficiency());
        assertEquals(99, player.getUnlockedRecipies().get(1001));
        var req = PlayerCookArgsReq.newBuilder().setRecipeId(1001).build();
        new HandlerPlayerCookArgsReq().handle(player.getSession(), new byte[0], req.toByteArray());
        var args = PlayerCookArgsRsp.parseFrom(last(PacketOpcodes.PlayerCookArgsRsp));
        assertEquals(0f, args.getQteRangeRatio());
    }

    @Test
    void nativeQueueAndRecipeTagsMatchThe72Schemas() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(24832, PacketOpcodes.CombineDataNotify);
        assertEquals(23233, PacketOpcodes.CompoundDataNotify);
        assertEquals(27588, PacketOpcodes.ForgeDataNotify);
        assertEquals(3732, PacketOpcodes.CookDataNotify);
        assertEquals(29739, PacketOpcodes.GetCompoundDataReq);
        assertEquals(23550, PacketOpcodes.GetCompoundDataRsp);
        assertEquals(1147, PacketOpcodes.ForgeGetQueueDataReq);
        assertEquals(3970, PacketOpcodes.ForgeGetQueueDataRsp);
        assertEquals(3024, PacketOpcodes.PlayerCookArgsReq);
        assertEquals(6026, PacketOpcodes.PlayerCookArgsRsp);
        var data = new PacketCombineDataNotify(List.of(7, 9)).getData();
        assertEquals(List.of(7, 9), CombineDataNotify.parseFrom(data).getCombineIdListList());
        assertEquals(Set.of(11), UnknownFieldSet.parseFrom(data).asMap().keySet());
        assertEquals(13, PlayerCookArgsReq.RECIPE_ID_FIELD_NUMBER);
        assertEquals(15, PlayerCookArgsRsp.QTE_RANGE_RATIO_FIELD_NUMBER);
    }
}
