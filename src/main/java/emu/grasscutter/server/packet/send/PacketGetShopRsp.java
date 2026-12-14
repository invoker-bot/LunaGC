package emu.grasscutter.server.packet.send;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.shop.*;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.net.proto.ShopGoodsOuterClass.ShopGoods;
import emu.grasscutter.net.proto.ShopOuterClass.Shop;
import emu.grasscutter.utils.Utils;

import java.util.*;
import java.util.stream.Collectors;

public class PacketGetShopRsp extends BasePacket {
    private static final boolean ITEMIZED_COSTS = BuildConfig.VERSION.equals("7.2.0");

    public PacketGetShopRsp(Player player, int shopType) {
        this(player, player.getServer().getShopSystem(), shopType);
    }

    public PacketGetShopRsp(Player player, ShopSystem manager, int shopType) {
        super(PacketOpcodes.GetShopRsp);
        setData(GetShopRspOuterClass.GetShopRsp.newBuilder()
                .setShop(previewShops(player, manager, List.of(shopType)).get(0)));
    }

    /** One time and one catalog for the batch, even if an administrator publishes a reload. */
    public static List<Shop> previewShops(Player player, ShopSystem manager, List<Integer> types) {
        synchronized (player.getInventory()) {
            var catalog = manager.getShopData();
            int now = Utils.getCurrentSeconds();
            return types.stream().mapToInt(Integer::intValue)
                    .mapToObj(type -> buildShopLocked(player, manager, catalog.get(type), type, now, true))
                    .toList();
        }
    }

    public static Shop buildShop(Player player, ShopSystem manager, int shopType) {
        return buildShop(player, manager, shopType, Utils.getCurrentSeconds());
    }

    public static Shop buildShop(Player player, ShopSystem manager, int shopType, int currentTs) {
        // Preserve the stateful builder used when binding activity schedules. Network reads use
        // previewShops and never create a limit, refresh saved counters or persist the player.
        synchronized (player.getInventory()) {
            return buildShopLocked(player, manager, manager.getShopData().get(shopType),
                    shopType, currentTs, false);
        }
    }

    private static Shop buildShopLocked(
            Player player, ShopSystem manager, List<ShopInfo> list, int shopType, int currentTs,
            boolean preview) {
        Shop.Builder shop = Shop.newBuilder().setShopType(shopType);
        if (!ITEMIZED_COSTS) shop.setCityId(1).setCityReputationLevel(10);
        var access = ActivityShop.resolve(player, shopType, currentTs * 1000L);
        if (!access.isOpen()) return shop.build();

        if (list != null) {
            List<ShopGoods> goodsList = new ArrayList<>();

            for (ShopInfo info : list) {
                if (!access.canDisplay(info)) continue;
                var item = info.resolveGoodsItem(currentTs);
                if (currentTs < info.getBeginTime()
                        || currentTs >= info.getEndTime()
                        || item == null
                        || item.getId() <= 0
                        || item.getCount() <= 0) continue;
                ShopGoods.Builder goods;
                try {
                    goods = describeGoods(info, item, access);
                } catch (ArithmeticException invalidTotal) {
                    // The inventory rejects an overflowing total. Never advertise it as free.
                    continue;
                }
                ShopLimit currentShopLimit = preview
                        ? access.previewLimit(player, info) : access.prepareLimit(player, info);
                int nextRefreshTime = ShopSystem.getShopNextRefreshTime(info);

                if (currentShopLimit != null) {
                    if (currentShopLimit.getNextRefreshTime() > 0
                            && currentShopLimit.getNextRefreshTime() <= currentTs) {
                        currentShopLimit.setHasBoughtInPeriod(0);
                        currentShopLimit.setNextRefreshTime(nextRefreshTime);
                    }
                    goods.setBoughtNum(currentShopLimit.getHasBoughtInPeriod());
                    goods.setNextRefreshTime(currentShopLimit.getNextRefreshTime());
                } else {
                    if (!preview) player.addShopLimit(goods.getGoodsId(), 0, nextRefreshTime);
                    goods.setNextRefreshTime(nextRefreshTime);
                }

                if (!SpecialCosmeticShop.kind(item.getId()).isEmpty()) {
                    goods.setSingleLimit(1);
                    if (SpecialCosmeticShop.owned(player, item.getId())) {
                        goods.setBoughtNum(Math.max(1, goods.getBoughtNum()));
                    }
                }

                goodsList.add(goods.build());
            }

            shop.addAllGoodsList(goodsList);
        }

        manager.getFreeStore().addProducts(shop, player);
        return shop.build();
    }

    /** Describe the accepted server good even if its shop closes during delivery. */
    public static ShopGoods.Builder describeGoods(
            ShopInfo info, ItemParamData item, ActivityShop.Access access) {
        var goods =
                ShopGoods.newBuilder()
                        .setGoodsId(info.getGoodsId())
                        .setGoodsItem(
                                ItemParamOuterClass.ItemParam.newBuilder()
                                        .setItemId(item.getId())
                                        .setCount(item.getCount()))
                        .setBeginTime(info.getBeginTime())
                        .setEndTime(info.getEndTime())
                        .setMinLevel(info.getMinLevel())
                        .setMaxLevel(info.getMaxLevel())
                        .setSingleLimit(info.getBuyLimit());
        if (ITEMIZED_COSTS) {
            var totals = new LinkedHashMap<Integer, Integer>();
            for (var cost : info.purchaseCosts()) {
                if (cost.getCount() != 0) totals.merge(cost.getId(), cost.getCount(), Math::addExact);
            }
            totals.forEach((id, count) -> goods.addCostItemList(
                    ItemParamOuterClass.ItemParam.newBuilder().setItemId(id).setCount(count)));
        } else {
            goods.setScoin(info.getScoin()).setHcoin(info.getHcoin())
                    .setMcoin(info.getMcoin()).setBeyondMcoin(info.getBeyondMcoin());
        }
        var sheet = access.sheet(info);
        if (sheet != null) {
            goods.setBeginTime(Math.max(info.getBeginTime(), sheet.beginTime()));
            goods.setEndTime(Math.min(info.getEndTime(), sheet.endTime()));
        }
        if (!ITEMIZED_COSTS && info.getCostItemList() != null) {
            goods.addAllCostItemList(
                    info.getCostItemList().stream()
                            .map(
                                    cost ->
                                            ItemParamOuterClass.ItemParam.newBuilder()
                                                    .setItemId(cost.getId())
                                                    .setCount(cost.getCount())
                                                    .build())
                            .collect(Collectors.toList()));
        }
        if (!SpecialCosmeticShop.kind(item.getId()).isEmpty()) goods.setSingleLimit(1);
        return goods;
    }
}
