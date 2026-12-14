package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.shop.*;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.GetShopBatchReqOuterClass.GetShopBatchReq;
import emu.grasscutter.net.proto.GetShopBatchRspOuterClass.GetShopBatchRsp;
import emu.grasscutter.net.proto.GetShopReqOuterClass.GetShopReq;
import emu.grasscutter.net.proto.GetShopRspOuterClass.GetShopRsp;
import emu.grasscutter.net.proto.PlayerRechargeDataNotifyOuterClass.PlayerRechargeDataNotify;
import emu.grasscutter.net.proto.ShopGoodsOuterClass.ShopGoods;
import emu.grasscutter.net.proto.ShopOuterClass.Shop;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.packet.recv.*;
import emu.grasscutter.server.packet.send.PacketGetShopRsp;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.*;

class ShopSnapshot72Test extends QuestTestFixture {
    private final AtomicInteger reads = new AtomicInteger();
    private final Int2ObjectMap<List<ShopInfo>> source = new Int2ObjectOpenHashMap<>();
    private ShopSystem manager;

    private static ShopInfo good(int id) {
        var good = new ShopInfo();
        good.setGoodsId(id);
        good.setGoodsItem(new ItemParamData(100001, 2));
        good.setScoin(10);
        good.setHcoin(20);
        good.setMcoin(30);
        good.setBeyondMcoin(40);
        good.setCostItemList(List.of(new ItemParamData(100002, 3), new ItemParamData(202, 5)));
        good.setBuyLimit(7);
        return good;
    }

    @BeforeEach
    void catalog() throws Exception {
        source.put(1001, List.of(good(7001)));
        source.put(1002, List.of(good(7002)));
        manager = new ShopSystem(player.server) {
            @Override public Int2ObjectMap<List<ShopInfo>> getShopData() {
                return reads.getAndIncrement() == 0 ? source : Int2ObjectMaps.emptyMap();
            }
        };
        replaceField(GameServer.class, player.server, "shopSystem", manager);
        player.getSession().setPlayer(player);
        player.packets.clear();
    }

    private GetShopBatchRsp batch(Integer... types) throws Exception {
        var request = GetShopBatchReq.newBuilder().addAllShopTypeList(Arrays.asList(types)).build();
        new HandlerGetShopBatchReq().handle(player.getSession(), new byte[0], request.toByteArray());
        assertEquals(2, player.packets.size());
        assertEquals(PacketOpcodes.PlayerRechargeDataNotify, player.packets.get(0).getOpcode());
        assertEquals(PacketOpcodes.GetShopBatchRsp, player.packets.get(1).getOpcode());
        return GetShopBatchRsp.parseFrom(player.packets.get(1).getData());
    }

    @Test
    void oneBatchUsesOneCatalogAndPreservesTheRequestedOrder() throws Exception {
        var reply = batch(1002, 1001, 1002);
        assertEquals(1, reads.get());
        assertEquals(List.of(1002, 1001), reply.getShopListList().stream().map(Shop::getShopType).toList());
        assertEquals(7002, reply.getShopList(0).getGoodsList(0).getGoodsId());
        assertEquals(7001, reply.getShopList(1).getGoodsList(0).getGoodsId());
    }

    @Test
    void passiveRefreshDoesNotWriteOrResetSavedPurchaseLimits() throws Exception {
        int past = Utils.getCurrentSeconds() - 100;
        player.addShopLimit(7001, 3, past);
        var limit = player.getGoodsLimit(7001);
        var reply = batch(1001);
        assertEquals(0, reply.getShopList(0).getGoodsList(0).getBoughtNum());
        assertEquals(3, limit.getHasBoughtInPeriod());
        assertEquals(past, limit.getNextRefreshTime());
        assertEquals(1, player.getShopLimit().size());
    }

    @Test
    void singleAndBatchReadFromTheSessionWithoutAllocatingLimits() throws Exception {
        var req = GetShopReq.newBuilder().setShopType(1001).build();
        new HandlerGetShopReq().handle(player.getSession(), new byte[0], req.toByteArray());
        assertEquals(2, player.packets.size());
        var single = GetShopRsp.parseFrom(player.packets.get(1).getData()).getShop();
        assertEquals(1, single.getGoodsListCount());
        assertTrue(player.getShopLimit().isEmpty());
        player.packets.clear();
        reads.set(0);
        assertEquals(single, batch(1001).getShopList(0));
        assertTrue(player.getShopLimit().isEmpty());
    }

    @Test
    void unverifiedCurrencyScalarsAreNeverEmittedOn72AndAllCostsAreShownOnce() throws Exception {
        var shop = PacketGetShopRsp.buildShop(player, manager, 1001);
        var item = shop.getGoodsList(0);
        if (!BuildConfig.VERSION.equals("7.2.0")) {
            assertEquals(10, item.getScoin());
            assertEquals(20, item.getHcoin());
            assertEquals(30, item.getMcoin());
            assertEquals(40, item.getBeyondMcoin());
            assertEquals(2, item.getCostItemListCount());
            return;
        }
        var costs = new LinkedHashMap<Integer, Integer>();
        for (var cost : item.getCostItemListList()) assertNull(costs.put(cost.getItemId(), cost.getCount()));
        assertEquals(Map.of(202, 15, 201, 20, 203, 30, 231, 40, 100002, 3), costs);
        assertEquals(0, item.getScoin() + item.getHcoin() + item.getMcoin() + item.getBeyondMcoin());
        assertEquals(7, item.getSingleLimit());
        assertEquals(1, ShopGoods.GOODS_ID_FIELD_NUMBER);
        var wire = UnknownFieldSet.parseFrom(item.toByteArray());
        assertEquals(5, wire.getField(5).getLengthDelimitedList().size());
        assertEquals(List.of(7L), wire.getField(1983).getVarintList());
        assertFalse(wire.hasField(2));
        assertTrue(wire.asMap().keySet().stream().allMatch(tag -> tag < 50000));
        assertTrue(UnknownFieldSet.parseFrom(shop.toByteArray()).asMap().keySet().stream()
                .allMatch(tag -> tag < 50000));
    }

    @Test
    void overflowInOneRowsCostsDoesNotHideOtherProductsOrAdvertiseAFreeItem() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var invalid = good(7003);
        invalid.setScoin(Integer.MAX_VALUE);
        source.put(1001, List.of(invalid, good(7001)));
        var preview = batch(1001).getShopList(0);
        assertEquals(1, preview.getGoodsListCount());
        assertEquals(7001, preview.getGoodsList(0).getGoodsId());
        assertTrue(player.getShopLimit().isEmpty());
    }

    @Test
    void priceTierAndBatchedShopUseSeparateVerifiedTags() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(24181, PacketOpcodes.GetShopBatchReq);
        assertEquals(26236, PacketOpcodes.GetShopBatchRsp);
        assertEquals(2678, PacketOpcodes.PlayerRechargeDataNotify);
        assertEquals(12, GetShopBatchReq.SHOP_TYPE_LIST_FIELD_NUMBER);
        assertEquals(10, GetShopBatchRsp.SHOP_LIST_FIELD_NUMBER);
        assertEquals(8825, PacketOpcodes.GetShopReq);
        assertEquals(6040, PacketOpcodes.GetShopRsp);
        assertEquals(15, GetShopRsp.SHOP_FIELD_NUMBER);
        var reply = batch(1001);
        assertEquals(1001, reply.getShopList(0).getShopType());
        var tiers = PlayerRechargeDataNotify.parseFrom(player.packets.get(0).getData());
        assertEquals(FreeStore.PRODUCT_PRICE_TIER_VERSION, tiers.getProductPriceTierVersion());
        assertEquals(13, PlayerRechargeDataNotify.PRODUCT_PRICE_TIER_LIST_FIELD_NUMBER);
    }
}
