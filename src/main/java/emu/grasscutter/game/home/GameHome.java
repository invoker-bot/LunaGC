package emu.grasscutter.game.home;

import dev.morphia.annotations.*;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.HomeWorldLevelData;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.inventory.RecipeUnlocks;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.proto.HomeAvatarTalkFinishInfoOuterClass.HomeAvatarTalkFinishInfo;
import emu.grasscutter.server.packet.send.*;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Data;
import lombok.experimental.FieldDefaults;

@Entity(value = "homes", useDiscriminator = false)
@Data
@FieldDefaults(level = AccessLevel.PRIVATE)
@Builder(builderMethodName = "of")
public class GameHome {
    public static final Set<Integer> HOME_SCENE_IDS =
            GameData.getSceneDataMap().values().stream()
                    .filter(
                            sceneData ->
                                    sceneData.getSceneType() == SceneType.SCENE_HOME_WORLD
                                            || sceneData.getSceneType() == SceneType.SCENE_HOME_ROOM)
                    .map(SceneData::getId)
                    .collect(Collectors.toUnmodifiableSet());
    public static final Set<Integer> HOME_MODULE_IDS =
            GameData.getHomeWorldModuleDataMap().isEmpty()
                    ? IntSets.fromTo(1, 6)
                    : GameData.getHomeWorldModuleDataMap().keySet();

    @Id String id;

    @Indexed(options = @IndexOptions(unique = true))
    long ownerUid;

    @Transient Player player;

    int level;
    int exp;
    int lastUpdatedTime;
    int nextUpdateTime;
    int storedCoin;
    int storedFetterExp;
    List<FurnitureMakeSlotItem> furnitureMakeSlotItemList;
    FurnitureTakeReceipt pendingFurnitureTake;
    FurnitureStartReceipt pendingFurnitureStart;
    FurnitureCancelReceipt pendingFurnitureCancel;
    FurnitureBulkReceipt pendingFurnitureBulk;
    Map<Integer, Integer> furnitureAssistanceDays;
    Map<Integer, FurnitureAssistanceRecord> furnitureAssistanceProfiles;
    @Transient transient FurnitureAssistance.Pending pendingFurnitureAssistanceWrite;
    Set<Integer> craftedFurnitureIds;
    ConcurrentHashMap<Integer, HomeSceneItem> sceneMap;
    ConcurrentHashMap<Integer, HomeSceneItem> mainHouseMap;
    Set<Integer> unlockedHomeBgmList;
    int enterHomeOption;
    Map<Integer, Set<Integer>> finishedTalkIdMap;
    Set<Integer> finishedRewardEventIdSet;

    public static GameHome getByUid(Integer uid) {
        var home = DatabaseHelper.getHomeByUid(uid);
        if (home == null) {
            home = GameHome.create(uid);
            home.save();
        } else {
            home.restoreCollections();
            if (home.migrateLegacyRooms()) home.save();
        }

        return home;
    }

    public static boolean doesHomeExist(int uid) {
        return DatabaseHelper.getHomeByUid(uid) != null;
    }

    public static GameHome create(Integer uid) {
        return GameHome.of()
                .ownerUid(uid)
                .level(1)
                .sceneMap(new ConcurrentHashMap<>())
                .mainHouseMap(new ConcurrentHashMap<>())
                .unlockedHomeBgmList(new HashSet<>())
                .finishedTalkIdMap(new HashMap<>())
                .finishedRewardEventIdSet(new HashSet<>())
                .build();
    }

    // Morphia may omit empty maps and lists. Loading an offline owner must not require a session.
    private void restoreCollections() {
        if (sceneMap == null) sceneMap = new ConcurrentHashMap<>();
        if (mainHouseMap == null) mainHouseMap = new ConcurrentHashMap<>();
        if (unlockedHomeBgmList == null) unlockedHomeBgmList = new HashSet<>();
        if (finishedTalkIdMap == null) finishedTalkIdMap = new HashMap<>();
        if (finishedRewardEventIdSet == null) finishedRewardEventIdSet = new HashSet<>();
        Stream.concat(sceneMap.values().stream(), mainHouseMap.values().stream()).forEach(scene -> {
            if (scene.getBlockItems() == null) scene.setBlockItems(new HashMap<>());
            scene.getBlockItems().values().stream()
                    .filter(Objects::nonNull)
                    .forEach(HomeBlockItem::reassignIfNull);
        });
    }

    private boolean migrateLegacyRooms() {
        // Old saves keyed the room by its own scene ID. Several outdoor modules can use the
        // same house style, so preserve ambiguous and conflicting layouts in their original map.
        boolean changed = false;
        for (var entry : new ArrayList<>(sceneMap.entrySet())) {
            int roomId = entry.getKey();
            var room = entry.getValue();
            if (roomId < 2200 || room.getSceneId() != roomId) continue;
            var candidates = sceneMap.entrySet().stream()
                    .filter(e -> e.getKey() == e.getValue().getSceneId())
                    .filter(e -> HOME_MODULE_IDS.contains(e.getKey() - 2000))
                    .filter(e -> e.getValue().getRoomSceneId() == roomId)
                    .map(Map.Entry::getKey)
                    .toList();
            if (candidates.size() == 1 && mainHouseMap.putIfAbsent(candidates.get(0), room) == null) {
                sceneMap.remove(roomId, room);
                changed = true;
            }
        }
        return changed;
    }

    private void syncHomeAvatarCostume() {
        var avatars = player.getAvatars();
        if (avatars == null || !avatars.isLoaded()) return;
        Stream.concat(sceneMap.values().stream(), mainHouseMap.values().stream())
                .flatMap(HomeLayout::blocks)
                .map(HomeBlockItem::getDeployNPCList)
                .filter(Objects::nonNull)
                .flatMap(Collection::stream)
                .filter(Objects::nonNull)
                .forEach(npc -> {
                    var avatar = avatars.getAvatarById(npc.getAvatarId());
                    if (avatar != null) npc.setCostumeId(avatar.getCostume());
                });
    }

    public void save() {
        DatabaseHelper.saveHome(this);
    }

    public Set<Integer> getCraftedFurnitureIds() {
        if (craftedFurnitureIds == null) craftedFurnitureIds = new HashSet<>();
        return craftedFurnitureIds;
    }

    public HomeSceneItem getHomeSceneItem(int sceneId) {
        if (sceneId >= 2200) {
            return this.getMainHouseItem(this.getPlayer().getCurrentRealmId() + 2000);
        }

        return sceneMap.computeIfAbsent(
                sceneId,
                e -> {
                    var defaultItem = GameData.getHomeworldDefaultSaveData().get(sceneId);
                    if (defaultItem != null) {
                        Grasscutter.getLogger()
                                .info("Set player {} home {} to initial setting", ownerUid, sceneId);
                    } else {
                        // Realm res missing bricks account, use default realm data to allow main house
                        defaultItem = GameData.getHomeworldDefaultSaveData().get(2001);
                    }

                    return HomeSceneItem.parseFrom(defaultItem, sceneId);
                });
    }

    public HomeSceneItem getMainHouseItem(int outdoorSceneId) {
        return this.getMainHouseMap()
                .computeIfAbsent(
                        outdoorSceneId,
                        integer -> {
                            var curHomeSceneItem = this.getHomeSceneItem(outdoorSceneId);
                            var roomSceneId = curHomeSceneItem.getRoomSceneId();
                            var defaultItem = GameData.getHomeworldDefaultSaveData().get(roomSceneId);
                            if (defaultItem == null) {
                                Grasscutter.getLogger().info("defaultItem == null! returns Liyue style house.");
                                return HomeSceneItem.parseFrom(
                                        GameData.getHomeworldDefaultSaveData().get(2202), 2202); // Liyue style
                            }

                            Grasscutter.getLogger()
                                    .info(
                                            "Set player {} main house {} to initial setting", this.ownerUid, roomSceneId);
                            return HomeSceneItem.parseFrom(defaultItem, roomSceneId);
                        });
    }

    public void onMainHouseChanged() {
        Grasscutter.getLogger().debug("main house changed!");
        var outdoor = this.getPlayer().getCurrentRealmId() + 2000;
        this.getMainHouseMap().remove(outdoor); // delete main house in current scene.
        this.getMainHouseItem(outdoor); // put new main house with default arrangement.
        this.save();

        this.getPlayer().getCurHomeWorld().getModuleManager().refreshMainHouse();
    }

    public void onOwnerLogin(Player player) {
        this.player = player; // update player pointer. (prevent offline player from sending packet)
        this.syncHomeAvatarCostume();
        this.fixModuleIdIfInvalid();
        player.getSession().send(new PacketHomeBasicInfoNotify(player, false));
        player.getSession().send(new PacketPlayerHomeCompInfoNotify(player));
        player.getSession().send(new PacketHomeComfortInfoNotify(player));
        player.getSession().send(new PacketFurnitureCurModuleArrangeCountNotify(player));
        player.getSession().send(new PacketHomeMarkPointNotify(player));
        player.getSession().send(new PacketHomeAvatarTalkFinishInfoNotify(player));
        player.getSession().send(new PacketHomeAllUnlockedBgmIdListNotify(player));
        player.getSession().send(new PacketHomeAvatarRewardEventNotify(player));
        player.getSession().send(new PacketHomeAvatarAllFinishRewardNotify(player));
        settleResources(player);
        player.getSession().send(new PacketHomeResourceNotify(player));
    }

    private void fixModuleIdIfInvalid() {
        if (this.player.hasSentLoginPackets() || this.player.getRealmList() == null) {
            return;
        }

        var owned = HomeLayout.ownedModules(player);
        if (owned.size() != player.getRealmList().size()) {
            player.setRealmList(new HashSet<>(owned));
        }

        if (this.player.getRealmList().isEmpty()) {
            this.player.setRealmList(null);
            this.player.save();
            return;
        }

        var world = player.getCurHomeWorld();
        if (!owned.contains(player.getCurrentRealmId()) || (world != null && !world.isRealmIdValid())) {
            int firstRId = owned.get(0);
            this.player.setCurrentRealmId(firstRId);
            this.player.save();
            Grasscutter.getLogger()
                    .info(
                            "Set player {}'s current realm id to {} cuz the id is invalid.",
                            this.player.getUid(),
                            firstRId);
        }

        if (world != null) world.refreshModuleManager();
    }

    public void onPlayerChangedAvatarCostume(Avatar avatar) {
        var world = this.player.getServer().getHomeWorldOrCreate(this.player);
        world.broadcastPacket(
                new PacketHomeAvatarCostumeChangeNotify(avatar.getAvatarId(), avatar.getCostume()));

        this.sceneMap.values().stream()
                .map(HomeSceneItem::getBlockItems)
                .map(Map::values)
                .flatMap(Collection::stream)
                .map(HomeBlockItem::getDeployNPCList)
                .flatMap(Collection::stream)
                .filter(homeNPCItem -> homeNPCItem.getAvatarId() == avatar.getAvatarId())
                .forEach(homeNPCItem -> homeNPCItem.setCostumeId(avatar.getCostume()));

        this.save();

        world.getPlayers().forEach(player -> player.sendPacket(new PacketHomeMarkPointNotify(player)));
    }

    // Tell the client the reward is claimed or realm unlocked
    public void onClaimReward(Player player) {
        player.getSession().send(new PacketPlayerHomeCompInfoNotify(player));
    }

    public Player getPlayer() {
        if (this.player == null)
            this.player = Grasscutter.getGameServer().getPlayerByUid((int) this.ownerUid, true);
        return this.player;
    }

    public HomeWorldLevelData getLevelData() {
        return GameData.getHomeWorldLevelDataMap().get(level);
    }

    public Set<Integer> onTalkedWithAvatar(int avatarId, int talkId) {
        if (this.finishedTalkIdMap == null) {
            this.finishedTalkIdMap = new HashMap<>();
        }

        this.finishedTalkIdMap.computeIfAbsent(avatarId, HashSet::new).add(talkId);
        this.save();

        return this.finishedTalkIdMap.get(avatarId);
    }

    public List<HomeAvatarTalkFinishInfo> toAvatarTalkFinishInfoProto() {
        if (this.finishedTalkIdMap == null) {
            this.finishedTalkIdMap = new HashMap<>();
        }

        return this.finishedTalkIdMap.entrySet().stream()
                .map(
                        e -> {
                            return HomeAvatarTalkFinishInfo.newBuilder()
                                    .setAvatarId(e.getKey())
                                    .addAllFinishTalkIdList(e.getValue())
                                    .build();
                        })
                .toList();
    }

    public boolean onClaimAvatarRewards(int eventId) {
        if (this.finishedRewardEventIdSet == null) {
            this.finishedRewardEventIdSet = new HashSet<>();
        }

        var success = this.finishedRewardEventIdSet.add(eventId);
        this.save();
        return success;
    }

    public boolean isRewardEventFinished(int eventId) {
        return this.finishedRewardEventIdSet != null && this.finishedRewardEventIdSet.contains(eventId);
    }

    public boolean addUnlockedHomeBgm(int homeBgmId) {
        if (!RecipeUnlocks.canUnlockHomeBgm(this, homeBgmId)) return false;
        if (!getUnlockedHomeBgmList().add(homeBgmId)) return false;

        var player = this.getPlayer();
        player.sendPacket(new PacketHomeNewUnlockedBgmIdListNotify(homeBgmId));
        player.sendPacket(new PacketHomeAllUnlockedBgmIdListNotify(player));
        save();
        return true;
    }

    public Set<Integer> getUnlockedHomeBgmList() {
        if (this.unlockedHomeBgmList == null) {
            this.unlockedHomeBgmList = new HashSet<>();
        }

        if (this.unlockedHomeBgmList.addAll(getDefaultUnlockedHomeBgmIds())) {
            save();
        }

        return this.unlockedHomeBgmList;
    }

    private Set<Integer> getDefaultUnlockedHomeBgmIds() {
        return GameData.getHomeWorldBgmDataMap().int2ObjectEntrySet().stream()
                .filter(e -> e.getValue().isDefaultUnlock())
                .map(Int2ObjectMap.Entry::getIntKey)
                .collect(Collectors.toUnmodifiableSet());
    }

    // Same as Player.java addExpDirectly
    public void addExp(Player player, int count) {
        exp += count;
        int reqExp = getExpRequired(level);

        while (exp >= reqExp && reqExp > 0) {
            exp -= reqExp;
            level += 1;
            reqExp = getExpRequired(level);

            // Update client level and exp
            player.getSession().send(new PacketHomeBasicInfoNotify(player, false));
        }

        // Update client home
        onOwnerLogin(player);
    }

    // The login path and the online tick share one clock. A newly created home has no prior
    // refresh boundary, even if it already owns a realm. Persist a new boundary at full capacity
    // too, so spending after reconnect cannot make an already covered interval payable again.
    private synchronized boolean settleResources(Player player) {
        if (ownerUid != player.getUid() || player.getHome() != this) return false;
        var now = ZonedDateTime.now();
        int time = Math.toIntExact(now.toEpochSecond());
        if (nextUpdateTime > time) return false;

        int next = Math.toIntExact(now.plusHours(1).truncatedTo(ChronoUnit.HOURS).toEpochSecond());
        long intervals = 0;
        if (nextUpdateTime > 0) {
            intervals = 1L + (time - nextUpdateTime) / 3600;
        } else if (lastUpdatedTime > 0 && lastUpdatedTime <= time) {
            // Older saves may only record the last settlement.
            intervals = (next - lastUpdatedTime - 1L) / 3600;
        }
        if (intervals > 0) {
            var rates = getComfortResources(player);
            creditResources(rates.get(0) * intervals, rates.get(1) * intervals);
        }
        lastUpdatedTime = time;
        nextUpdateTime = next;
        save();
        return true;
    }

    public void takeHomeCoin(Player player) {
        player.getInventory().addItem(204, storedCoin);
        player
                .getBattlePassManager()
                .triggerMission(
                        emu.grasscutter.game.props.WatcherTriggerType.TRIGGER_HOME_COIN, 0, storedCoin);
        storedCoin = 0;
        save();
        player.getSession().send(new PacketHomeResourceNotify(player));
    }

    public void takeHomeFetter(Player player) {
        List<Integer> invitedAvatars = new ArrayList<>();

        // Outdoors avatars
        sceneMap
                .get(player.getCurrentRealmId() + 2000)
                .getBlockItems()
                .forEach(
                        (i, e) -> {
                            e.getDeployNPCList()
                                    .forEach(
                                            id -> {
                                                invitedAvatars.add(id.getAvatarId());
                                            });
                        });

        // Check as realm 5 inside is not in defaults and will be null
        if (Objects.nonNull(mainHouseMap.get(player.getCurrentRealmId() + 2000))) {
            // Indoors avatars
            mainHouseMap
                    .get(player.getCurrentRealmId() + 2000)
                    .getBlockItems()
                    .forEach(
                            (i, e) -> {
                                e.getDeployNPCList()
                                        .forEach(
                                                id -> {
                                                    invitedAvatars.add(id.getAvatarId());
                                                });
                            });
        }

        // Add exp to all avatars
        invitedAvatars.forEach(
                id -> {
                    var avatar = player.getAvatars().getAvatarById(id);
                    player
                            .getServer()
                            .getInventorySystem()
                            .upgradeAvatarFetterLevel(player, avatar, storedFetterExp);
                });

        storedFetterExp = 0;
        save();
        player.getSession().send(new PacketHomeResourceNotify(player));
    }

    public void updateHourlyResources(Player player) {
        if (settleResources(player)) player.getSession().send(new PacketHomeResourceNotify(player));
    }

    /** Legacy explicit credit entry point. Normal ticks always go through settleResources. */
    public synchronized void storeResources(Player player, int owedCoin, int owedFetter) {
        if (ownerUid != player.getUid() || player.getHome() != this) return;
        var rates = getComfortResources(player);
        creditResources(owedCoin == 0 ? rates.get(0) : owedCoin,
                owedFetter == 0 ? rates.get(1) : owedFetter);
        save();
    }

    private void creditResources(long coin, long fetter) {
        int maxCoin = getMaxCoin(level);
        int maxFetter = getMaxFetter(level);
        if (coin > 0 && storedCoin < maxCoin) {
            storedCoin = (int) Math.min(maxCoin, storedCoin + coin);
        }
        if (fetter > 0 && storedFetterExp < maxFetter) {
            storedFetterExp = (int) Math.min(maxFetter, storedFetterExp + fetter);
        }
    }

    public List<Integer> getComfortResources(Player player) {
        if (player.getHome() != this || ownerUid != player.getUid()) return List.of(0, 0);
        var modules = HomeLayout.ownedModules(player);
        if (modules.isEmpty()) return List.of(0, 0);
        int highestComfort = 0;
        for (int moduleId : modules) {
            var layout = HomeLayout.read(player, moduleId);
            int outdoor = layout.outdoorComfort().stream().mapToInt(Integer::intValue).sum();
            highestComfort = Math.max(highestComfort, outdoor + layout.roomComfort());
        }

        // Determine hourly resources
        if (highestComfort >= 20000) {
            return List.of(30, 5);
        } else if (highestComfort >= 15000) {
            return List.of(28, 5);
        } else if (highestComfort >= 12000) {
            return List.of(26, 5);
        } else if (highestComfort >= 10000) {
            return List.of(24, 4);
        } else if (highestComfort >= 8000) {
            return List.of(22, 4);
        } else if (highestComfort >= 6000) {
            return List.of(20, 4);
        } else if (highestComfort >= 4500) {
            return List.of(16, 3);
        } else if (highestComfort >= 3000) {
            return List.of(12, 3);
        } else if (highestComfort >= 2000) {
            return List.of(8, 2);
        } else return List.of(4, 2);
    }

    private int getExpRequired(int level) {
        HomeWorldLevelData levelData = GameData.getHomeWorldLevelDataMap().get(level);
        return levelData != null ? levelData.getExp() : 0;
    }

    public int getMaxCoin(int level) {
        var levelData = GameData.getHomeWorldLevelDataMap().get(level);
        return levelData != null ? levelData.getHomeCoinStoreLimit() : 0;
    }

    public int getMaxFetter(int level) {
        var levelData = GameData.getHomeWorldLevelDataMap().get(level);
        return levelData != null ? levelData.getHomeFetterExpStoreLimit() : 0;
    }
}
