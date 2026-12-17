package emu.grasscutter.game.shop;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.proto.*;
import org.junit.jupiter.api.Test;

/** Wire fixtures follow the verified client's reader/writer tags, not old fork schemas. */
class StoreProtocolTest {
    @Test
    void beyondMallRequestCarriesSelectedShopAndResponseEchoesIt() throws Exception {
        // 7.1 Sender 0x147256a80 and parser for client type 14262.
        var req =
                GetShopmallDataReqOuterClass.GetShopmallDataReq.parseFrom(
                        fixture("500170f09c06", "380160f09c06"));
        var shopField = req.getDescriptorForType().findFieldByName("shop_type");
        assertNotNull(shopField);
        assertEquals(forVersion(14, 12), shopField.getNumber());
        assertEquals(102000, req.getField(shopField));
        var rsp =
                GetShopmallDataRspOuterClass.GetShopmallDataRsp.parseFrom(
                        fixture("58f09c067801", "20f09c067001"));
        assertEquals(1, rsp.getParam());
        assertEquals(102000, rsp.getShopType());
    }

    @Test
    void beyondMallOnlyAdvertisesBeyondCategoriesAndEchoesSelection() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
        var manager = new ShopSystem(null);
        var base = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<java.util.List<ShopInfo>>();
        var live = new ShopInfo();
        live.setGoodsItem(new emu.grasscutter.data.common.ItemParamData(262502, 1));
        base.put(102000, java.util.List.of(live));
        var expired = new ShopInfo();
        expired.setGoodsItem(new emu.grasscutter.data.common.ItemParamData(263935, 1));
        expired.setEndTime(1);
        base.put(104000, java.util.List.of(expired));
        manager.getCatalog().replaceBase(base);
        var rsp =
                GetShopmallDataRspOuterClass.GetShopmallDataRsp.parseFrom(
                        new emu.grasscutter.server.packet.send.PacketGetShopmallDataRsp(manager, 102000, 1)
                                .getData());
        assertEquals(102000, rsp.getShopType());
        assertEquals(1, rsp.getParam());
        assertTrue(rsp.getShopTypeListList().contains(102000));
        assertTrue(rsp.getShopTypeListList().contains(100000));
        assertFalse(rsp.getShopTypeListList().contains(900));
        assertFalse(rsp.getShopTypeListList().contains(1001));
        assertFalse(rsp.getShopTypeListList().contains(104000));
    }

    @Test
    void beyondPriceAndRechargeHaveDistinctClientTags() throws Exception {
        // 7.1 ShopGoods reader: tag 0x2160 -> cost for virtual item 231 (field 1068).
        var goods =
                ShopGoodsOuterClass.ShopGoods.parseFrom(fixture("e042e807", "2a0608e70110e807"));
        if (V72) {
            assertEquals(231, goods.getCostItemList(0).getItemId());
            assertEquals(1000, goods.getCostItemList(0).getCount());
            assertEquals(0, goods.getBeyondMcoin());
        } else assertEquals(1000, goods.getBeyondMcoin());
        assertEquals(0, goods.getMcoin());
        var req = RechargeReqOuterClass.RechargeReq.parseFrom(fixture("1a030a0162", "4a030a0162"));
        assertTrue(req.hasBeyondMcoinProduct());
        assertEquals("b", req.getBeyondMcoinProduct().getProductId());
        assertFalse(req.hasMcoinProduct());
    }

    @Test
    void goodsUseNativeLevelLimitAndCurrencyFields() throws Exception {
        // 7.1 Reader 0x14c846ab0, consumer 0x149a58d60 and limit check 0x149a57404.
        var goods =
                ShopGoodsOuterClass.ShopGoods.parseFrom(fixture("580470054864784b", "20042a0508ca0110642a0508cb01104bf87b05"));
        assertEquals(4, goods.getMinLevel());
        assertEquals(5, goods.getSingleLimit());
        if (V72) {
            assertEquals(2, goods.getCostItemListCount());
            assertEquals(202, goods.getCostItemList(0).getItemId());
            assertEquals(100, goods.getCostItemList(0).getCount());
            assertEquals(203, goods.getCostItemList(1).getItemId());
            assertEquals(75, goods.getCostItemList(1).getCount());
            assertEquals(0, goods.getScoin() + goods.getMcoin());
        } else {
            assertEquals(100, goods.getScoin());
            assertEquals(75, goods.getMcoin());
        }
    }

    @Test
    void recommendedAndPaimonEntrancesMatchTheNativeShopEnum() {
        assertEquals(900, ShopType.SHOP_TYPE_RECOMMEND.shopTypeId);
        assertEquals(1001, ShopType.SHOP_TYPE_PAIMON.shopTypeId);
    }

    @Test
    void monthlyCardEnablesTheRecommendedEntrance() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
        var manager = new ShopSystem(null);
        // Control the empty exchange catalogue: Shop.json and earlier tests may already load it.
        manager.getCatalog().replaceBase(new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>());
        var rsp =
                GetShopmallDataRspOuterClass.GetShopmallDataRsp.parseFrom(
                        new emu.grasscutter.server.packet.send.PacketGetShopmallDataRsp(manager).getData());
        assertTrue(rsp.getShopTypeListList().containsAll(java.util.List.of(900, 902, 903)));
        // An empty exchange shop has no entrance; cash products remain independently available.
        assertFalse(rsp.getShopTypeListList().contains(1001));
        var goods = new ShopInfo();
        goods.setGoodsItem(new emu.grasscutter.data.common.ItemParamData(202, 1));
        var base = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<java.util.List<ShopInfo>>();
        base.put(1001, java.util.List.of(goods));
        manager.getCatalog().replaceBase(base);
        var loaded = GetShopmallDataRspOuterClass.GetShopmallDataRsp.parseFrom(
                new emu.grasscutter.server.packet.send.PacketGetShopmallDataRsp(manager).getData());
        assertTrue(loaded.getShopTypeListList().contains(1001));
    }

    @Test
    void recommendedPageHasTheCardInItsOwnProductLookup(
            @org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
        var manager = new ShopSystem(null);
        var player =
                new emu.grasscutter.game.player.Player() {
                    @Override
                    public void save() {}
                };
        // 0x149000729 selects shop 900 before looking up recommendation config 101.
        var recommended =
                emu.grasscutter.server.packet.send.PacketGetShopRsp.buildShop(player, manager, 900);
        var packages =
                emu.grasscutter.server.packet.send.PacketGetShopRsp.buildShop(player, manager, 902);
        assertEquals(1, recommended.getCardProductListCount());
        assertEquals(packages.getCardProductListList(), recommended.getCardProductListList());
        assertEquals("ys_chn_blessofmoon_tier5", recommended.getCardProductList(0).getProductId());
        var store = new FreeStore(new ShopCatalog(dir.resolve("ShopOverrides.json")));
        store.load();
        store.setEnabled("card:101", false);
        for (int type : java.util.List.of(900, 902)) {
            var shop = ShopOuterClass.Shop.newBuilder().setShopType(type);
            store.addProducts(shop, player);
            assertEquals(0, shop.getCardProductListCount());
        }
    }

    @Test
    void batchRequestReadsTheClientsPackedShopList() throws Exception {
        var req =
                GetShopBatchReqOuterClass.GetShopBatchReq.parseFrom(
                        fixture("5a0486078707", "620486078707"));
        assertEquals(java.util.List.of(902, 903), req.getShopTypeListList());
    }

    @Test
    void cardAndCrystalsUseTheClientsDistinctLists() throws Exception {
        // field 1: card with product ID "c"; field 9: crystals with product ID "m".
        var shop =
                ShopOuterClass.Shop.parseFrom(fixture("0a030a01634a030a016d", "6a030a01633a030a016d"));
        assertEquals("c", shop.getCardProductList(0).getProductId());
        assertEquals("m", shop.getMcoinProductList(0).getProductId());
    }

    @Test
    void batchResponseHasNativeShopAndRetcodeFields() throws Exception {
        var rsp =
                GetShopBatchRspOuterClass.GetShopBatchRsp.parseFrom(
                        fixture("22034086075001", "52037886071001"));
        assertEquals(902, rsp.getShopList(0).getShopType());
        assertEquals(1, rsp.getRetcode());
    }

    @Test
    void unsupportedOrMixedProductsAreRejectedBeforeCallingTheLocalStore() throws Exception {
        var replies = new java.util.ArrayList<emu.grasscutter.net.packet.BasePacket>();
        var session = new emu.grasscutter.server.game.GameSession(null) {
            @Override public void send(emu.grasscutter.net.packet.BasePacket packet) {
                replies.add(packet);
            }
        };
        var handler = new emu.grasscutter.server.packet.recv.HandlerRechargeReq();
        // An unrecognized product alongside the ordinary pass must not be treated as a pass order.
        for (byte[] payload : java.util.List.of(
                new byte[0],
                fixture("0a030a017062030a0163", "12030a017022030a0163"),
                fixture("0a030a01707a030a0175", "12030a017062030a0175"))) {
            handler.handle(session, new byte[0], payload);
            assertEquals(1, replies.size());
            var response = replies.remove(0);
            assertEquals(forVersion(22306, 27370), response.getOpcode());
            assertNotEquals(0, RechargeRspOuterClass.RechargeRsp.parseFrom(response.getData()).getRetcode());
        }
    }

    @Test
    void regularPassAndCrystalProductsHaveDistinctNativeSlots() throws Exception {
        var pass = RechargeReqOuterClass.RechargeReq.parseFrom(
                fixture("0a030a0170", "12030a0170"));
        assertTrue(pass.hasPlayProduct());
        assertEquals("p", pass.getPlayProduct().getProductId());
        assertFalse(pass.hasMcoinProduct());
        var crystal = RechargeReqOuterClass.RechargeReq.parseFrom(
                fixture("72030a016d", "5a030a016d"));
        assertEquals("m", crystal.getMcoinProduct().getProductId());
        assertFalse(crystal.hasPlayProduct());
    }

    @Test
    void rechargeRequestReadsOnlyTheSupportedProducts() throws Exception {
        var req = RechargeReqOuterClass.RechargeReq.parseFrom(fixture("62030a0163", "22030a0163"));
        assertTrue(req.hasCardProduct());
        assertEquals("c", req.getCardProduct().getProductId());
        var rsp = RechargeRspOuterClass.RechargeRsp.parseFrom(fixture("2801620163", "60015a0163"));
        assertEquals(1, rsp.getRetcode());
        assertEquals("c", rsp.getProductId());
    }

    @Test
    void battlePassQueryUsesVerifiedRequestAndResponseTags() throws Exception {
        var req =
                GetBattlePassProductReqOuterClass.GetBattlePassProductReq.parseFrom(fixture("4802", "6002"));
        assertEquals(2, req.getPlayType());
        var rsp =
                GetBattlePassProductRspOuterClass.GetBattlePassProductRsp.parseFrom(
                        fixture("22013030027a0170", "4a01300802220170"));
        assertEquals("0", rsp.getPriceTier());
        assertEquals(2, rsp.getPlayType());
        assertEquals("p", rsp.getProductId());
    }

    @Test
    void battlePassMissionClaimAndWeeklyPointsUseClientFields() throws Exception {
        var req =
                TakeBattlePassMissionPointReqOuterClass.TakeBattlePassMissionPointReq.parseFrom(
                        fixture("22020102", "7a020102"));
        assertEquals(java.util.List.of(1, 2), req.getMissionIdListList());
        assertEquals(forVersion(23648, 4994), emu.grasscutter.net.packet.PacketOpcodes.TakeBattlePassMissionPointReq);
        var rsp =
                TakeBattlePassMissionPointRspOuterClass.TakeBattlePassMissionPointRsp.parseFrom(
                        fixture("40016a020102", "30011a020102"));
        assertEquals(1, rsp.getRetcode());
        assertEquals(java.util.List.of(1, 2), rsp.getMissionIdListList());
        var schedule =
                BattlePassScheduleOuterClass.BattlePassSchedule.parseFrom(fixture("48087878", "38087078"));
        assertEquals(8, schedule.getPaidPlatformFlags());
        assertEquals(120, schedule.getCurCyclePoints());
    }
}
