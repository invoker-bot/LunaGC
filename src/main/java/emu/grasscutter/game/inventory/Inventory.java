package emu.grasscutter.game.inventory;

import static emu.grasscutter.config.Configuration.INVENTORY_LIMITS;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.ItemParamData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.avatar.*;
import emu.grasscutter.game.activity.ActivityCurrencies;
import emu.grasscutter.game.player.*;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.props.ItemUseAction.UseItemParams;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.game.quest.QuestMaterialPayment;
import emu.grasscutter.game.shop.BeyondCurrency;
import emu.grasscutter.game.tps.TpsWeaponSystem;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.server.event.player.PlayerObtainItemEvent;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.*;
import it.unimi.dsi.fastutil.longs.*;
import java.util.*;
import javax.annotation.Nullable;
import lombok.val;

public class Inventory extends BasePlayerManager implements Iterable<GameItem> {
    private final Long2ObjectMap<GameItem> store;
    private final Int2ObjectMap<InventoryTab> inventoryTypes;

    public Inventory(Player player) {
        super(player);

        this.store = new Long2ObjectOpenHashMap<>();
        this.inventoryTypes = new Int2ObjectOpenHashMap<>();

        this.createInventoryTab(ItemType.ITEM_WEAPON, new EquipInventoryTab(INVENTORY_LIMITS.weapons));
        this.createInventoryTab(
                ItemType.ITEM_RELIQUARY, new EquipInventoryTab(INVENTORY_LIMITS.relics));
        this.createInventoryTab(
                ItemType.ITEM_MATERIAL, new MaterialInventoryTab(INVENTORY_LIMITS.materials));
        this.createInventoryTab(
                ItemType.ITEM_FURNITURE, new MaterialInventoryTab(INVENTORY_LIMITS.furniture));
        this.createInventoryTab(ItemType.ITEM_TPS_WEAPON,
                new MaterialInventoryTab(TpsWeaponSystem.TPS_WEAPON_ITEM_LIMIT));
    }

    public AvatarStorage getAvatarStorage() {
        return this.getPlayer().getAvatars();
    }

    public Long2ObjectMap<GameItem> getItems() {
        return store;
    }

    public Int2ObjectMap<InventoryTab> getInventoryTypes() {
        return inventoryTypes;
    }

    public InventoryTab getInventoryTab(ItemType type) {
        return getInventoryTypes().get(type.getValue());
    }

    public void createInventoryTab(ItemType type, InventoryTab tab) {
        this.getInventoryTypes().put(type.getValue(), tab);
    }

    /**
     * Finds the first item in the inventory with the given item id.
     *
     * @param itemId The item id to search for.
     * @return The first item found with the given item id, or null if no item was
     */
    public GameItem getFirstItem(int itemId) {
        return this.getItems().values().stream()
                .filter(item -> item.getItemId() == itemId)
                .findFirst()
                .orElse(null);
    }

    public GameItem getItemByGuid(long id) {
        return this.getItems().get(id);
    }

    @Nullable public InventoryTab getInventoryTabByItemId(int itemId) {
        val itemData = GameData.getItemDataMap().get(itemId);
        if (itemData == null || itemData.getItemType() == null) {
            return null;
        }
        return getInventoryTab(itemData.getItemType());
    }

    @Nullable public GameItem getItemById(int itemId) {
        val inventoryTab = this.getInventoryTabByItemId(itemId);
        return inventoryTab != null ? inventoryTab.getItemById(itemId) : null;
    }

    public int getItemCountById(int itemId) {
        var itemData = GameData.getItemDataMap().get(itemId);
        if (itemData != null && itemData.getItemType() == ItemType.ITEM_VIRTUAL)
            return this.getVirtualItemCount(itemId);
        val inventoryTab = this.getInventoryTabByItemId(itemId);
        return inventoryTab != null ? inventoryTab.getItemCountById(itemId) : 0;
    }

    public boolean addItem(int itemId) {
        return addItem(itemId, 1);
    }

    public boolean addItem(int itemId, int count) {
        return addItem(itemId, count, null);
    }

    public boolean addItem(int itemId, int count, ActionReason reason) {
        ItemData itemData = GameData.getItemDataMap().get(itemId);

        if (itemData == null) {
            return false;
        }

        GameItem item = new GameItem(itemData, count);

        return addItem(item, reason);
    }

    public boolean addItem(GameItem item) {
        return addItem(item, false);
    }

    /**
     * Adds an item, optionally bypassing the use-on-gain interception.
     *
     * @param item The item to add.
     * @param skipUseOnGain Items flagged useOnGain are consumed by putItem() and never reach the bag,
     *     which is right for a dropped bundle but wrong for one that was bought and paid for. Passing
     *     true puts the item in the store like any other, so the player actually receives it and can
     *     open it themselves.
     * @return True if the item was stored or its immediate effect was accepted.
     */
    public boolean addItem(GameItem item, boolean skipUseOnGain) {
        return addItem(item, skipUseOnGain, true);
    }

    /** Login initialization is announced later by PlayerStoreNotify. */
    public boolean addItem(GameItem item, boolean skipUseOnGain, boolean notify) {
        var book = skipUseOnGain ? null : BookUnlocks.definition(item.getItemData());
        if (book != null && (item.getCount() != 1 || BookUnlocks.owned(player, item.getItemId())))
            return false;
        var admission = putItem(item, skipUseOnGain);
        GameItem result = admission.stored();

        if (result != null) {
            TpsWeaponSystem.onMaterialsChanged(this.player, List.of(result.getItemId()), notify);
            this.triggerAddItemEvents(result);
            if (notify) getPlayer().sendPacket(new PacketStoreItemChangeNotify(result));

            // Call PlayerObtainItemEvent.
            new PlayerObtainItemEvent(this.getPlayer(), item).call();
            return true;
        }

        if (admission.accepted() || book != null && BookUnlocks.owned(player, item.getItemId())) {
            this.triggerAddItemEvents(item);
            new PlayerObtainItemEvent(this.getPlayer(), item).call();
            return true;
        }

        return false;
    }

    public boolean addItem(GameItem item, ActionReason reason) {
        return addItem(item, reason, false);
    }

    public boolean addItem(GameItem item, ActionReason reason, boolean forceNotify) {
        return addItem(item, reason, forceNotify, false);
    }

    public boolean addItem(
            GameItem item, ActionReason reason, boolean forceNotify, boolean skipUseOnGain) {
        boolean result = addItem(item, skipUseOnGain);

        // putItem() bails out on a null itemData, so an unknown item id gets this far with none.
        var itemData = item.getItemData();
        if (itemData != null && itemData.getMaterialType() == MaterialType.MATERIAL_AVATAR) {
            getPlayer()
                    .sendPacket(
                            new PacketAddNoGachaAvatarCardNotify(
                                    (item.getItemId() % 1000) + 10000000, reason, item));
        }

        if (reason != null && (forceNotify || result)) {
            getPlayer().sendPacket(new PacketItemAddHintNotify(item, reason));
        }

        return result;
    }

    public boolean addItem(ItemParamData itemParam) {
        return addItem(itemParam, null);
    }

    public boolean addItem(ItemParamData itemParam, ActionReason reason) {
        if (itemParam == null) return false;
        return addItem(itemParam.getId(), itemParam.getCount(), reason);
    }

    public void addItems(Collection<GameItem> items) {
        this.addItems(items, null);
    }

    public void addItems(Collection<GameItem> items, ActionReason reason) {
        List<GameItem> changedItems = new ArrayList<>();
        List<GameItem> acquiredItems = new ArrayList<>();
        for (var item : items) {
            if (item.getItemId() == 0) continue;
            var admission = putItem(item, false);
            GameItem result = admission.stored();

            if (result != null) {
                this.triggerAddItemEvents(result);
                changedItems.add(result);
                acquiredItems.add(result);
            } else if (admission.accepted()) {
                this.triggerAddItemEvents(item);
                acquiredItems.add(item);
            }
        }
        if (!changedItems.isEmpty()) {
            TpsWeaponSystem.onMaterialsChanged(
                    this.player,
                    changedItems.stream()
                            .map(GameItem::getItemId)
                            .collect(java.util.stream.Collectors.toSet()),
                    true);
            getPlayer().sendPacket(new PacketStoreItemChangeNotify(changedItems));
        }
        if (reason != null && !acquiredItems.isEmpty()) {
            // Include accepted immediate effects, while stored stacks use their actual merged item.
            getPlayer().sendPacket(new PacketItemAddHintNotify(acquiredItems, reason));
        }
    }

    /**
     * Checks to see if the player has the item in their inventory. This will succeed if the player
     * has at least the minimum count of the item.
     *
     * @param itemId The item id to check for.
     * @param minCount The minimum count of the item to check for.
     * @return True if the player has the item, false otherwise.
     */
    public boolean hasItem(int itemId, int minCount) {
        return hasItem(itemId, minCount, false);
    }

    /**
     * Checks to see if the player has the item in their inventory.
     *
     * @param itemId The item id to check for.
     * @param count The count of the item to check for.
     * @param enforce If true, the player must have the exact amount. If false, the player must have
     *     at least the amount.
     * @return True if the player has the item, false otherwise.
     */
    public boolean hasItem(int itemId, int count, boolean enforce) {
        var item = this.getFirstItem(itemId);
        if (item == null) return false;

        return enforce ? item.getCount() == count : item.getCount() >= count;
    }

    /**
     * Checks to see if the player has the item in their inventory. This is not exact.
     *
     * @param items A map of item game IDs to their count.
     * @return True if the player has the items, false otherwise.
     */
    public boolean hasAllItems(Collection<ItemParam> items) {
        for (var item : items) {
            if (!this.hasItem(item.getItemId(), item.getCount(), false)) return false;
        }

        return true;
    }

    private void triggerAddItemEvents(GameItem result) {
        try {
            getPlayer()
                    .getBattlePassManager()
                    .triggerMission(
                            WatcherTriggerType.TRIGGER_OBTAIN_MATERIAL_NUM,
                            result.getItemId(),
                            result.getCount());
            getPlayer()
                    .getActivityManager()
                    .triggerWatcher(
                            WatcherTriggerType.TRIGGER_OBTAIN_MATERIAL_NUM,
                            String.valueOf(result.getItemId()),
                            String.valueOf(result.getCount()));
            getPlayer()
                    .getQuestManager()
                    .queueEvent(
                            QuestContent.QUEST_CONTENT_OBTAIN_ITEM, result.getItemId(), result.getCount());
        } catch (Exception e) {
            Grasscutter.getLogger().debug("triggerAddItemEvents failed", e);
        }
    }

    private void triggerRemItemEvents(GameItem item, int removeCount) {
        try {
            getPlayer()
                    .getBattlePassManager()
                    .triggerMission(WatcherTriggerType.TRIGGER_COST_MATERIAL, item.getItemId(), removeCount);
            getPlayer()
                    .getQuestManager()
                    .queueEvent(QuestContent.QUEST_CONTENT_ITEM_LESS_THAN, item.getItemId(), item.getCount());
        } catch (Exception e) {
            Grasscutter.getLogger().debug("triggerRemItemEvents failed", e);
        }
    }

    public void addItemParams(Collection<ItemParam> items) {
        addItems(
                items.stream().map(param -> new GameItem(param.getItemId(), param.getCount())).toList(),
                null);
    }

    public void addItemParamDatas(Collection<ItemParamData> items) {
        addItemParamDatas(items, null);
    }

    public void addItemParamDatas(Collection<ItemParamData> items, ActionReason reason) {
        addItems(
                items.stream().map(param -> new GameItem(param.getItemId(), param.getCount())).toList(),
                reason);
    }

    private record ItemAdmission(GameItem stored, boolean accepted) {
        private static final ItemAdmission REJECTED = new ItemAdmission(null, false);

        static ItemAdmission stored(GameItem item) {
            return new ItemAdmission(item, true);
        }
    }

    private synchronized ItemAdmission putItem(GameItem item, boolean skipUseOnGain) {
        // Dont add items that dont have a valid item definition.
        var data = item.getItemData();
        if (data == null) return ItemAdmission.REJECTED;
        if (data.getItemType() == ItemType.ITEM_VIRTUAL && ActivityCurrencies.contains(item.getItemId())
                && !ActivityCurrencies.canCredit(player, item.getItemId(), item.getCount())) return ItemAdmission.REJECTED;
        if (data.getItemType() == ItemType.ITEM_TPS_WEAPON
                && getInventoryTab(ItemType.ITEM_TPS_WEAPON).getItemById(item.getItemId()) != null) return ItemAdmission.REJECTED;
        try {
            this.player.getProgressManager().addItemObtainedHistory(item.getItemId(), item.getCount());
        } catch (Exception e) {
            Grasscutter.getLogger().debug("addItemObtainedHistory failed", e);
        }

        if (!skipUseOnGain && data.isUseOnGain()) {
            var params = new UseItemParams(this.player, data.getUseTarget());
            params.usedItemId = data.getId();
            boolean accepted = this.player.getServer().getInventorySystem().useItemDirect(data, params);
            // Replaying the drop must not repeat an effect already applied by a partial recipe.
            return new ItemAdmission(null, accepted || params.anyActionApplied);
        }

        // Add item to inventory store
        ItemType type = item.getItemData().getItemType();
        InventoryTab tab = getInventoryTab(type);

        // Add
        switch (type) {
            case ITEM_TPS_WEAPON:
                if (tab.getSize() >= tab.getMaxCapacity()) return ItemAdmission.REJECTED;
                item.setCount(1);
                this.putItem(item, tab);
                TpsWeaponSystem.reconcileAccessories(this.player, item);
                item.save();
                return ItemAdmission.stored(item);
            case ITEM_WEAPON:
            case ITEM_RELIQUARY:
                if (tab.getSize() >= tab.getMaxCapacity()) {
                    return ItemAdmission.REJECTED;
                }
                // Duplicates cause problems
                item.setCount(Math.max(item.getCount(), 1));
                // Adds to inventory
                this.putItem(item, tab);
                // Set ownership and save to db
                item.save();
                return ItemAdmission.stored(item);
            case ITEM_VIRTUAL:
                // Handle
                return this.addVirtualItem(item.getItemId(), item.getCount())
                        ? ItemAdmission.stored(item) : ItemAdmission.REJECTED;
            default:
                switch (item.getItemData().getMaterialType()) {
                    case MATERIAL_AVATAR:
                    case MATERIAL_FLYCLOAK:
                    case MATERIAL_COSTUME:
                    case MATERIAL_NAMECARD:
                    case MATERIAL_AVATAR_TRACE:
                    case MATERIAL_WEAPON_SKIN:
                        Grasscutter.getLogger()
                                .warn(
                                        "Attempted to add a "
                                                + item.getItemData().getMaterialType().name()
                                                + " to inventory, but item definition lacks isUseOnGain. This indicates a Resources error.");
                        return ItemAdmission.REJECTED;
                    default:
                        if (tab == null) {
                            return ItemAdmission.REJECTED;
                        }
                        GameItem existingItem = tab.getItemById(item.getItemId());
                        if (existingItem == null) {
                            // Item type didnt exist before, we will add it to main inventory map if there is
                            // enough space
                            if (tab.getSize() >= tab.getMaxCapacity()) {
                                return ItemAdmission.REJECTED;
                            }
                            this.putItem(item, tab);
                            // Set ownership and save to db
                            item.save();
                            return ItemAdmission.stored(item);
                        } else {
                            // Add count
                            existingItem.setCount(
                                    Math.min(
                                            existingItem.getCount() + item.getCount(),
                                            item.getItemData().getStackLimit()));
                            existingItem.save();
                            return ItemAdmission.stored(existingItem);
                        }
                }
        }
    }

    private synchronized void putItem(GameItem item, InventoryTab tab) {
        this.player.getCodex().checkAddedItem(item);
        // Set owner and guid FIRST!
        item.setOwner(this.player);
        item.checkIsNew(this);
        // Put in item store
        getItems().put(item.getGuid(), item);
        if (tab != null) {
            tab.onAddItem(item);
        }
    }

    private boolean addVirtualItem(int itemId, int count) {
        var beyondProperty = BeyondCurrency.propertyForItem(itemId);
        if (beyondProperty != null) {
            this.player.setProperty(
                    beyondProperty, Math.addExact(this.player.getProperty(beyondProperty), count));
            return true;
        }
        if (ActivityCurrencies.contains(itemId)) return ActivityCurrencies.credit(player, itemId, count);
        switch (itemId) {
            case 101 -> // Character exp
            this.player.getTeamManager().getActiveTeam().stream()
                    .map(e -> e.getAvatar())
                    .forEach(
                            avatar ->
                                    this.player
                                            .getServer()
                                            .getInventorySystem()
                                            .upgradeAvatar(this.player, avatar, count));
            case 102 -> // Adventure exp
            this.player.addExpDirectly(count);
            case 105 -> // Companionship exp
            this.player.getTeamManager().getActiveTeam().stream()
                    .map(e -> e.getAvatar())
                    .forEach(
                            avatar ->
                                    this.player
                                            .getServer()
                                            .getInventorySystem()
                                            .upgradeAvatarFetterLevel(
                                                    this.player, avatar, count * (this.player.isInMultiplayer() ? 2 : 1)));
            case 106 -> // Resin
            this.player.getResinManager().addResin(count);
            case 107 -> // Legendary Key
            this.player.addLegendaryKey(count);
            case 121 -> // Home exp
            this.player.getHome().addExp(this.player, count);
            case 201 -> // Primogem
            this.player.setPrimogems(this.player.getPrimogems() + count);
            case 202 -> // Mora
            this.player.setMora(this.player.getMora() + count);
            case 203 -> // Genesis Crystals
            this.player.setCrystals(this.player.getCrystals() + count);
            case 204 -> // Home Coin
            this.player.setHomeCoin(this.player.getHomeCoin() + count);
            case 207 -> this.player.setProperty(
                    PlayerProperty.PROP_PLAYER_MUSIC_GAME_BOOK_COIN,
                    Math.addExact(
                            this.player.getProperties().getOrDefault(
                                    PlayerProperty.PROP_PLAYER_MUSIC_GAME_BOOK_COIN.getId(), 0),
                            count));
            default -> { return false; }
        }
        return true;
    }

    private GameItem payVirtualItem(int itemId, int count) {
        var beyondProperty = BeyondCurrency.propertyForItem(itemId);
        if (beyondProperty != null) {
            this.player.setProperty(
                    beyondProperty, Math.subtractExact(this.player.getProperty(beyondProperty), count));
            return null;
        }
        switch (itemId) {
            case 201 -> // Primogem
            player.setPrimogems(player.getPrimogems() - count);
            case 202 -> // Mora
            player.setMora(player.getMora() - count);
            case 203 -> // Genesis Crystals
            player.setCrystals(player.getCrystals() - count);
            case 106 -> // Resin
            player.getResinManager().useResin(count);
            case 107 -> // LegendaryKey
            player.useLegendaryKey(count);
            case 204 -> // Home Coin
            player.setHomeCoin(player.getHomeCoin() - count);
            case 207 -> player.setProperty(
                    PlayerProperty.PROP_PLAYER_MUSIC_GAME_BOOK_COIN,
                    Math.subtractExact(
                            player.getProperties().getOrDefault(
                                    PlayerProperty.PROP_PLAYER_MUSIC_GAME_BOOK_COIN.getId(), 0),
                            count));
            default -> {
                var gameItem = getInventoryTab(ItemType.ITEM_MATERIAL).getItemById(itemId);
                removeItem(gameItem, count);
                return gameItem;
            }
        }
        return null;
    }

    private int getVirtualItemCount(int itemId) {
        var beyondProperty = BeyondCurrency.propertyForItem(itemId);
        if (beyondProperty != null) return this.player.getProperty(beyondProperty);
        if (ActivityCurrencies.contains(itemId)) return ActivityCurrencies.balance(player, itemId);
        switch (itemId) {
            case 201: // Primogem
                return this.player.getPrimogems();
            case 202: // Mora
                return this.player.getMora();
            case 203: // Genesis Crystals
                return this.player.getCrystals();
            case 106: // Resin
                return this.player.getProperty(PlayerProperty.PROP_PLAYER_RESIN);
            case 107: // Legendary Key
                return this.player.getProperty(PlayerProperty.PROP_PLAYER_LEGENDARY_KEY);
            case 204: // Home Coin
                return this.player.getHomeCoin();
            case 207:
                return this.player.getProperties().getOrDefault(
                        PlayerProperty.PROP_PLAYER_MUSIC_GAME_BOOK_COIN.getId(), 0);
            default:
                GameItem item =
                        getInventoryTab(ItemType.ITEM_MATERIAL)
                                .getItemById(
                                        itemId); // What if we ever want to operate on weapons/relics/furniture? :S
                return (item == null) ? 0 : item.getCount();
        }
    }

    public synchronized boolean payItem(int id, int count) {
        if (count < 0) return false;
        if (count == 0) return true;
        if (ActivityCurrencies.contains(id)) return ActivityCurrencies.pay(player, Map.of(id, count));
        if (this.getVirtualItemCount(id) < count) return false;
        this.payVirtualItem(id, count);
        return true;
    }

    public boolean payItem(ItemParamData costItem) {
        return this.payItem(costItem.getId(), costItem.getCount());
    }

    public boolean payItems(ItemParamData[] costItems) {
        return this.payItems(costItems, 1, null);
    }

    public boolean payItems(ItemParamData[] costItems, int quantity) {
        return this.payItems(costItems, quantity, null);
    }

    public synchronized boolean payItems(
            ItemParamData[] costItems, int quantity, ActionReason reason) {
        return costItems != null && this.payItems(Arrays.asList(costItems), quantity, reason);
    }

    public boolean payItems(Iterable<ItemParamData> costItems) {
        return this.payItems(costItems, 1, null);
    }

    public boolean payItems(Iterable<ItemParamData> costItems, int quantity) {
        return this.payItems(costItems, quantity, null);
    }

    public synchronized boolean payItems(
            Iterable<ItemParamData> costItems, int quantity, ActionReason reason) {
        if (costItems == null || quantity <= 0) return false;
        // Snapshot once, combine duplicate IDs and finish every arithmetic/balance check first.
        // This also supports an Iterable backed by a single-use iterator.
        var totals = new Int2IntLinkedOpenHashMap();
        try {
            for (var cost : costItems) {
                if (cost == null || cost.getCount() < 0) return false;
                if (cost.getCount() == 0) continue;
                if (cost.getId() <= 0) return false;
                int required = Math.multiplyExact(cost.getCount(), quantity);
                totals.put(cost.getId(), Math.addExact(totals.get(cost.getId()), required));
            }
        } catch (ArithmeticException invalidCost) {
            return false;
        }
        for (var cost : totals.int2IntEntrySet())
            if (getVirtualItemCount(cost.getIntKey()) < cost.getIntValue()) return false;
        var activityCosts = new HashMap<Integer, Integer>();
        for (var cost : totals.int2IntEntrySet())
            if (ActivityCurrencies.contains(cost.getIntKey())) activityCosts.put(cost.getIntKey(), cost.getIntValue());
        if (!ActivityCurrencies.pay(player, activityCosts)) return false;
        for (var cost : totals.int2IntEntrySet())
            if (!activityCosts.containsKey(cost.getIntKey())) this.payVirtualItem(cost.getIntKey(), cost.getIntValue());
        return true;
    }

    public void removeItems(List<GameItem> items) {
        // TODO Bulk delete
        for (GameItem item : items) {
            this.removeItem(item, item.getCount());
        }
    }

    /**
     * Performs a bulk delete of items.
     *
     * @param items A map of item game IDs to the amount of items to remove.
     */
    public void removeItems(Collection<ItemParam> items) {
        for (var entry : items) {
            this.removeItem(entry.getItemId(), entry.getCount());
        }
    }

    public boolean removeItem(long guid) {
        return removeItem(guid, 1);
    }

    /**
     * Removes an item from the player's inventory. This uses the item ID to find the first stack of
     * the item's type.
     *
     * @param itemId The ID of the item to remove.
     * @param count The amount of items to remove.
     * @return True if the item was removed, false otherwise.
     */
    public synchronized boolean removeItem(int itemId, int count) {
        var item = this.getItems().values().stream().filter(i -> i.getItemId() == itemId).findFirst();

        // Check if the item is in the player's inventory.
        return item.filter(gameItem -> this.removeItem(gameItem, count)).isPresent();
    }

    public synchronized boolean removeItem(long guid, int count) {
        var item = this.getItemByGuid(guid);

        if (item == null) {
            return false;
        }

        return removeItem(item, count);
    }

    /**
     * Removes an item by its item ID.
     *
     * @param itemId The ID of the item to remove.
     * @param count The amount of items to remove.
     * @return True if the item was removed, false otherwise.
     */
    public synchronized boolean removeItemById(int itemId, int count) {
        var item = this.getItems().values().stream().filter(i -> i.getItemId() == itemId).findFirst();

        // Check if the item is in the player's inventory.
        return item.filter(gameItem -> this.removeItem(gameItem, count)).isPresent();
    }

    public synchronized boolean removeItem(GameItem item) {
        return removeItem(item, item.getCount());
    }

    public synchronized boolean removeItem(GameItem item, int count) {
        // Sanity check
        if (count <= 0 || item == null) {
            return false;
        }
        if (item.getItemType() == ItemType.ITEM_RELIQUARY
                && getPlayer().getArtifactTransmuter().hasReshapeCandidate(item)) return false;
        if (TpsWeaponSystem.isTpsWeapon(item)
                && getPlayer().getTpsReportTransaction().isPending()) return false;

        int countBefore = item.getCount();

        if (item.getItemData().isEquip()) {
            item.setCount(0);
        } else {
            item.setCount(item.getCount() - count);
        }

        if (item.getCount() <= 0) {
            // Remove from inventory tab too
            InventoryTab tab = null;
            if (item.getItemData() != null) {
                tab = getInventoryTab(item.getItemData().getItemType());
            }
            // Remove if less than 0
            deleteItem(item, tab);
            //
            getPlayer().sendPacket(new PacketStoreItemDelNotify(item));
        } else {
            getPlayer().sendPacket(new PacketStoreItemChangeNotify(item));
        }

        // Battle pass trigger
        // Must be measured against the count from before the removal, otherwise this reports the
        // leftover stack size (or a negative number) instead of how many were actually taken.
        int removeCount = Math.min(count, countBefore);
        this.triggerRemItemEvents(item, removeCount);

        // Update in db
        item.save();
        TpsWeaponSystem.onMaterialsChanged(this.player, List.of(item.getItemId()), true);
        if (item.getCount() <= 0 && (this.player.getWidgetId() == item.getItemId()
                || this.player.getWidgetPetId() == item.getItemId())) this.player.getWidgets().refresh();

        // Returns true on success
        return true;
    }

    /** Reserve owned food quietly; effects and cost watchers must wait for acknowledged payment. */
    protected synchronized boolean reserveForUse(GameItem item, int count) {
        if (item == null || count <= 0 || item.getCount() < count || item.getOwnerId() != player.getUid()
                || getItemByGuid(item.getGuid()) != item || item.getItemData() == null
                || item.getItemData().getId() != item.getItemId()
                || !FoodItemUse.isFood(item.getItemData())) return false;
        var tab = getInventoryTab(ItemType.ITEM_MATERIAL);
        if (tab == null || tab.getItemById(item.getItemId()) != item) return false;
        item.setCount(item.getCount() - count);
        if (item.getCount() == 0) deleteItem(item, tab);
        return true;
    }

    /** A rejected food action restores the original identity without obtain/cost watcher events. */
    synchronized boolean restoreUseReservation(GameItem item, int before, int count) {
        if (item == null || count <= 0 || before < count || item.getCount() != before - count
                || item.getOwnerId() != player.getUid()) return false;
        var tab = getInventoryTab(ItemType.ITEM_MATERIAL);
        if (tab == null) return false;
        if (item.getCount() == 0) {
            if (getItemByGuid(item.getGuid()) != null || tab.getItemById(item.getItemId()) != null
                    || tab.getSize() >= tab.getMaxCapacity()) return false;
            item.getSaveGuard().authorizeFoodRefund(player,before,count);
            item.setCount(before);
            getItems().put(item.getGuid(), item);
            tab.onAddItem(item);
        } else {
            if (getItemByGuid(item.getGuid()) != item || tab.getItemById(item.getItemId()) != item)
                return false;
            item.getSaveGuard().authorizeFoodRefund(player,before,count);
            item.setCount(before);
        }
        return true;
    }

    synchronized void announceUseReservation(GameItem item, int before, int count) {
        if (item.getCount() != before - count
                || (item.getCount() > 0 ? getItemByGuid(item.getGuid()) != item
                                      : getItemByGuid(item.getGuid()) != null))
            throw new IllegalStateException("Reserved stack changed before notification");
        if (item.getCount() == 0) player.sendPacket(new PacketStoreItemDelNotify(item));
        else player.sendPacket(new PacketStoreItemChangeNotify(item));
        triggerRemItemEvents(item, count);
    }

    /** A retry must also recognize the tombstone of a fully consumed stack. */
    private boolean paidQuestCost(QuestMaterialPayment.Cost cost, String operationId) {
        var stored = new ItemSaveGuard.MongoStorage(DatabaseManager.getGameDatastore())
                .read(new org.bson.types.ObjectId(cost.getObjectId()));
        return stored != null && Objects.equals(stored.get("ownerId"), player.getUid())
                && Objects.equals(stored.get("itemId"), cost.getItemId())
                && operationId.equals(stored.getString("questPaymentId"));
    }

    /** Charge the exact reserved stack. Only acknowledged changes reach inventory observers. */
    public synchronized void debitQuestCost(
            QuestMaterialPayment.Cost cost, String operationId, java.util.function.Consumer<Object> save) {
        var item = getItemById(cost.getItemId());
        if (item == null || item.getObjectId() == null
                || !item.getObjectId().toHexString().equals(cost.getObjectId())) {
            if (paidQuestCost(cost, operationId)) return;
            throw new IllegalStateException("Reserved quest material changed");
        }
        synchronized (item) {
            if (item.getOwnerId() != player.getUid() || item.getItemType() != ItemType.ITEM_MATERIAL
                    || item.getItemId() != cost.getItemId() || getItemByGuid(item.getGuid()) != item) {
                throw new IllegalStateException("Reserved quest material has a different owner or identity");
            }
            var previous = item.getQuestPaymentId();
            if (operationId.equals(previous)) {
                if (paidQuestCost(cost, operationId)) {
                    if (item.getCount() == 0) deleteItem(item, getInventoryTab(ItemType.ITEM_MATERIAL));
                    return;
                }
                // A previous write could not be confirmed. Only its exact pending balance is safe.
                if (item.getCount() != cost.getBefore() - cost.getCount())
                    throw new IllegalStateException("Uncertain quest material balance");
                save.accept(item);
            } else {
                if (item.getCount() != cost.getBefore() || item.isDeleted() || item.isLocked()
                        || cost.getCount() <= 0 || cost.getCount() > item.getCount()) {
                    throw new IllegalStateException("Reserved quest material is unavailable");
                }
                item.setCount(item.getCount() - cost.getCount());
                item.setQuestPaymentId(operationId);
                try {
                    save.accept(item);
                } catch (RuntimeException error) {
                    // A lost write acknowledgement is not evidence that the database rejected it.
                    item.getSaveGuard().resolvePending(DatabaseManager.getGameDatastore());
                    if (!paidQuestCost(cost, operationId)) {
                        item.setQuestPaymentId(previous);
                        item.setCount(cost.getBefore());
                        throw error;
                    }
                }
            }
            if (item.getCount() == 0) deleteItem(item, getInventoryTab(ItemType.ITEM_MATERIAL));
        }
        announceUseReservation(item, cost.getBefore(), cost.getCount());
        TpsWeaponSystem.onMaterialsChanged(player, List.of(item.getItemId()), true);
        if (item.getCount() == 0 && (player.getWidgetId() == item.getItemId()
                || player.getWidgetPetId() == item.getItemId())) player.getWidgets().refresh();
    }

    private void deleteItem(GameItem item, InventoryTab tab) {
        getItems().remove(item.getGuid());
        if (tab != null) {
            tab.onRemoveItem(item);
        }
        if (TpsWeaponSystem.isTpsWeapon(item)) TpsWeaponSystem.onWeaponRemoved(this.player, item);
    }

    public boolean equipItem(long avatarGuid, long equipGuid) {
        Avatar avatar = getPlayer().getAvatars().getAvatarByGuid(avatarGuid);
        GameItem item = this.getItemByGuid(equipGuid);

        if (avatar != null && item != null) {
            return avatar.equipItem(item, true);
        }

        return false;
    }

    public boolean unequipItem(long avatarGuid, int slot) {
        Avatar avatar = getPlayer().getAvatars().getAvatarByGuid(avatarGuid);
        EquipType equipType = EquipType.getTypeByValue(slot);

        if (avatar != null && equipType != EquipType.EQUIP_WEAPON) {
            if (avatar.unequipItem(equipType)) {
                getPlayer().sendPacket(new PacketAvatarEquipChangeNotify(avatar, equipType));
                avatar.recalcStats();
                return true;
            }
        }

        return false;
    }

    public void loadFromDatabase() {
        if (this.isLoaded()) return;

        // Wait for avatars to load.
        Utils.waitFor(this.getPlayer().getAvatars()::isLoaded);

        List<GameItem> items = DatabaseHelper.getInventoryItems(getPlayer());

        for (GameItem item : items) {
            // Should never happen
            if (item.getObjectId() == null) {
                continue;
            }

            ItemData itemData = GameData.getItemDataMap().get(item.getItemId());
            if (itemData == null) {
                continue;
            }

            item.setItemData(itemData);

            InventoryTab tab = null;
            if (item.getItemData() != null) {
                tab = getInventoryTab(item.getItemData().getItemType());
            }

            if (item.getItemType() == ItemType.ITEM_TPS_WEAPON) {
                if (tab.getItemById(item.getItemId()) != null) {
                    Grasscutter.getLogger().warn("Duplicate TPS weapon {} in player {} inventory", item.getItemId(), player.getUid());
                    continue;
                }
                item.setCount(1);
            }
            this.putItem(item, tab);

            // Equip to a character if possible
            if (item.isEquipped() && item.getItemType() != ItemType.ITEM_TPS_WEAPON) {
                Avatar avatar = getPlayer().getAvatars().getAvatarById(item.getEquipCharacter());
                boolean hasEquipped = false;

                if (avatar != null) {
                    hasEquipped = avatar.equipItem(item, false);
                }

                if (!hasEquipped) {
                    item.setEquipCharacter(0);
                    item.save();
                }
            }
        }

        TpsWeaponSystem.restoreAccessories(this.player);

        // Load avatars after inventory.
        this.getPlayer().getAvatars().postLoad();
        this.setLoaded(true);
    }

    @Override
    public Iterator<GameItem> iterator() {
        return this.getItems().values().iterator();
    }
}
