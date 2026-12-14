package emu.grasscutter.game.player;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import dev.morphia.annotations.*;

import emu.grasscutter.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.PlayerLevelData;
import emu.grasscutter.data.excels.world.WeatherData;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.*;
import emu.grasscutter.game.ability.AbilityManager;
import emu.grasscutter.game.achievement.Achievements;
import emu.grasscutter.game.activity.ActivityManager;
import emu.grasscutter.game.avatar.*;
import emu.grasscutter.game.battlepass.BattlePassManager;
import emu.grasscutter.game.beyond.BeyondCloset;
import emu.grasscutter.game.beyond.BeyondProgress;
import emu.grasscutter.game.city.CityInfoData;
import emu.grasscutter.game.dungeons.DungeonReturnLocation;
import emu.grasscutter.game.entity.GameEntity;
import emu.grasscutter.game.expedition.ExpeditionInfo;
import emu.grasscutter.game.friends.*;
import emu.grasscutter.game.gacha.PlayerGachaInfo;
import emu.grasscutter.game.home.*;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.mail.*;
import emu.grasscutter.game.managers.*;
import emu.grasscutter.game.managers.cooking.*;
import emu.grasscutter.game.managers.deforestation.DeforestationManager;
import emu.grasscutter.game.managers.energy.EnergyManager;
import emu.grasscutter.game.managers.forging.*;
import emu.grasscutter.game.managers.mapmark.*;
import emu.grasscutter.game.managers.stamina.StaminaManager;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.quest.QuestManager;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.reliquary.*;
import emu.grasscutter.game.shop.ShopLimit;
import emu.grasscutter.game.talk.TalkManager;
import emu.grasscutter.game.tower.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.net.proto.AbilityInvokeEntryOuterClass.AbilityInvokeEntry;
import emu.grasscutter.net.proto.AttackResultOuterClass.AttackResult;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.GadgetInteractReqOuterClass.GadgetInteractReq;
import emu.grasscutter.net.proto.MpSettingTypeOuterClass.MpSettingType;
import emu.grasscutter.net.proto.OnlinePlayerInfoOuterClass.OnlinePlayerInfo;
import emu.grasscutter.net.proto.PlayerLocationInfoOuterClass.PlayerLocationInfo;
import emu.grasscutter.net.proto.ProfilePictureOuterClass.ProfilePicture;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass.PropChangeReason;
import emu.grasscutter.net.proto.SocialDetailOuterClass.SocialDetail;
import emu.grasscutter.plugin.api.PlayerHook;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.SceneRegion;
import emu.grasscutter.server.event.player.*;
import emu.grasscutter.server.game.*;
import emu.grasscutter.server.game.GameSession.SessionState;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.*;
import emu.grasscutter.utils.objects.FieldFetch;

import it.unimi.dsi.fastutil.ints.*;

import lombok.*;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;

@Entity(value = "players", useDiscriminator = false)
public class Player implements PlayerHook, FieldFetch {
    // How far below a dungeon's entry point a saved position may be before onLogin treats it as a
    // void snapshot taken mid-fight and moves the player back to born_pos.
    private static final float LOGIN_FLOOR_MARGIN = 100f;

    @Id private int id;

    @Getter private PlayerSaveStamp saveStamp;
    @Transient private transient PlayerSaveGuard saveGuard;

    public synchronized PlayerSaveGuard getSaveGuard() {
        if (saveGuard == null) saveGuard = new PlayerSaveGuard(this, saveStamp, false);
        return saveGuard;
    }

    void setSaveStamp(PlayerSaveStamp stamp) {
        this.saveStamp = stamp;
    }

    public synchronized void resolvePendingSave() {
        if (saveGuard != null) saveGuard.resolvePending(DatabaseManager.getGameDatastore());
    }

    @Indexed(options = @IndexOptions(unique = true))
    @Getter
    private String accountId;

    private transient volatile Account account;
    @Getter @Setter private transient volatile GameSession session;
    private transient long accountRefreshSequence;

    @Getter private String nickname;
    @Getter private String signature;
    @Getter private int headImage;
    private ProfileCosmetics profileCosmetics = new ProfileCosmetics();

    public synchronized ProfileCosmetics getProfileCosmetics() {
        if (profileCosmetics == null) profileCosmetics = new ProfileCosmetics();
        return profileCosmetics;
    }

    public ProfilePicture getProfilePicture() {
        return getProfileCosmetics().toProto(getHeadImage());
    }

    public synchronized boolean selectProfilePicture(int pictureId) {
        if (!getProfileCosmetics().selectPicture(this, pictureId)) return false;
        var portrait = getProfilePicture();
        headImage = portrait.getAvatarId() == 0 ? pictureId : portrait.getAvatarId();
        updateProfile();
        save();
        return true;
    }

    public synchronized boolean selectProfileFrame(int frameId) {
        if (!getProfileCosmetics().selectFrame(frameId)) return false;
        updateProfile();
        save();
        return true;
    }

    public synchronized boolean unlockProfilePicture(int pictureId, int sourceItem) {
        if (!getProfileCosmetics().unlockPicture(pictureId, sourceItem)) return false;
        save();
        sendPacket(new PacketGetAllUnlockProfileDataRsp(this));
        return true;
    }

    public synchronized boolean unlockProfileFrame(int frameId) {
        if (!getProfileCosmetics().unlockFrame(frameId)) return false;
        save();
        sendPacket(new PacketGetAllUnlockProfileDataRsp(this));
        return true;
    }

    @Getter private Map<Integer, Set<Integer>> sceneTags;
    @Getter private int nameCardId = 210001;
    @Getter private Position position;
    @Getter @Setter private Position prevPos;
    @Getter @Setter private Position prevPosForHome;
    @Getter @Setter private int prevScene;
    @Getter private DungeonReturnLocation dungeonReturnLocation;
    @Getter private Position rotation;
    @Getter private PlayerBirthday birthday;
    @Getter private PlayerCodex codex;
    @Getter @Setter private boolean showAvatars;
    @Getter @Setter private List<Integer> showAvatarList;
    @Getter @Setter private List<Integer> showNameCardList;
    @Getter private Map<Integer, Integer> properties;
    @Getter @Setter private int currentRealmId;
    @Getter @Setter private transient boolean isInEditMode;
    @Getter @Setter private int widgetId;
    @Getter @Setter private int widgetPetId;
    @Getter(AccessLevel.PACKAGE) @Setter(AccessLevel.PACKAGE)
    private volatile Set<Integer> musicGameBookThemes = new HashSet<>();
    @Getter(AccessLevel.PACKAGE) @Setter(AccessLevel.PACKAGE)
    private volatile Map<Integer, MusicGameBookRecordData> musicGameBookRecords = new HashMap<>();
    @Getter(AccessLevel.PACKAGE) @Setter(AccessLevel.PACKAGE)
    private volatile MusicGameBookSettingsData musicGameBookSettings;
    @Getter(AccessLevel.PACKAGE) @Setter(AccessLevel.PACKAGE)
    private volatile List<Integer> musicGameBookMods;
    @Transient private transient MusicGameBook musicGameBook;

    public MusicGameBook getMusicGameBook() {
        synchronized (getInventory()) {
            if (musicGameBook == null) musicGameBook = new MusicGameBook(this);
            return musicGameBook;
        }
    }

    private ArtifactTransmuterData artifactTransmuterData;
    @Transient private transient ArtifactTransmuter artifactTransmuter;

    public ArtifactTransmuterData getArtifactTransmuterData() {
        synchronized (getInventory()) {
            if (artifactTransmuterData == null) artifactTransmuterData = new ArtifactTransmuterData();
            return artifactTransmuterData;
        }
    }

    public ArtifactTransmuter getArtifactTransmuter() {
        synchronized (getInventory()) {
            if (artifactTransmuter == null) artifactTransmuter = new ArtifactTransmuter(this);
            return artifactTransmuter;
        }
    }
    @Getter(lombok.AccessLevel.PACKAGE) @Setter(lombok.AccessLevel.PACKAGE)
    private Map<Integer, Integer> lunchBoxFood = new HashMap<>();
    private volatile Map<Integer, Long> itemUseCooldowns = new HashMap<>();

    public synchronized long getItemUseCooldownEnd(int group) {
        var end = itemUseCooldowns == null ? null : itemUseCooldowns.get(group);
        return group > 0 && end != null && end > 0 ? end : 0;
    }

    /** Read-only copy: publishing a packet must not migrate or save a queried player. */
    public synchronized Map<Integer, Long> itemUseCooldownSnapshot(long now) {
        if (now < 0) throw new IllegalArgumentException("Invalid item cooldown clock");
        var snapshot = new TreeMap<Integer, Long>();
        if (itemUseCooldowns != null) {
            itemUseCooldowns.forEach(
                    (group, end) -> {
                        if (group != null && group > 0 && end != null && end > now)
                            snapshot.put(group, end);
                    });
        }
        return Collections.unmodifiableMap(snapshot);
    }

    /** Publish a new snapshot so asynchronous persistence never iterates a mutating map. */
    public void rememberItemUseCooldown(int group, long end) {
        if (group <= 0 || end <= 0) throw new IllegalArgumentException("Invalid item cooldown");
        synchronized (this) {
            var next = itemUseCooldowns == null ? new HashMap<Integer, Long>()
                    : new HashMap<>(itemUseCooldowns);
            next.merge(group, end, Math::max);
            itemUseCooldowns = next;
        }
        save();
    }
    @Transient private transient volatile WidgetManager widgets;

    public WidgetManager getWidgets() {
        var value = widgets;
        if (value == null) synchronized (this) {
            if (widgets == null) widgets = new WidgetManager(this);
            value = widgets;
        }
        return value;
    }
    @Getter @Setter private int sceneId;
    @Getter @Setter private int regionId;
    @Getter private int mainCharacterId;
    @Getter @Setter private boolean inGodMode;
    @Getter @Setter private boolean unlimitedStamina;

    @Getter private Set<Integer> nameCardList;
    @Getter private Set<Integer> flyCloakList;
    @Getter private Set<Integer> traceEffectList;
    @Getter private Set<Integer> costumeList;
    private Set<Integer> weaponSkinList = new HashSet<>();
    private List<Integer> tpsLoadout = new ArrayList<>();
    @Getter @Setter private boolean tpsLoadoutInitialized;
    private Map<Integer, Integer> tpsAmmunition = new HashMap<>();
    private Map<Integer, Integer> tpsMagazineAmmunition = new HashMap<>();
    @Getter @Setter private emu.grasscutter.game.tps.TpsSupplyReceipt pendingTpsSupply;
    @Transient private transient emu.grasscutter.game.tps.TpsSupplyTransaction tpsSupplyTransaction;

    public synchronized emu.grasscutter.game.tps.TpsSupplyTransaction getTpsSupplyTransaction() {
        if(tpsSupplyTransaction==null)
            tpsSupplyTransaction=new emu.grasscutter.game.tps.TpsSupplyTransaction(this);
        return tpsSupplyTransaction;
    }

    public void saveTpsAmmunition() { DatabaseHelper.saveGameSync(this); }
    @Getter @Setter private emu.grasscutter.game.tps.TpsReportReceipt lastTpsReport;
    @Transient private transient emu.grasscutter.game.tps.TpsReportTransaction tpsReportTransaction;

    public synchronized emu.grasscutter.game.tps.TpsReportTransaction getTpsReportTransaction() {
        if(tpsReportTransaction==null)
            tpsReportTransaction=new emu.grasscutter.game.tps.TpsReportTransaction(this);
        return tpsReportTransaction;
    }
    @Transient private transient emu.grasscutter.game.tps.TpsAmmunitionInvocations tpsAmmunitionInvocations;

    public synchronized emu.grasscutter.game.tps.TpsAmmunitionInvocations getTpsAmmunitionInvocations() {
        if (tpsAmmunitionInvocations == null)
            tpsAmmunitionInvocations = new emu.grasscutter.game.tps.TpsAmmunitionInvocations();
        return tpsAmmunitionInvocations;
    }

    public synchronized List<Integer> getTpsLoadout() {
        if (tpsLoadout == null) tpsLoadout = new ArrayList<>();
        return tpsLoadout;
    }

    public synchronized Map<Integer, Integer> getTpsAmmunition() {
        if (tpsAmmunition == null) tpsAmmunition = new HashMap<>();
        return tpsAmmunition;
    }

    public synchronized Map<Integer, Integer> getTpsMagazineAmmunition() {
        if (tpsMagazineAmmunition == null) tpsMagazineAmmunition = new HashMap<>();
        return tpsMagazineAmmunition;
    }

    public synchronized Set<Integer> getWeaponSkinList() {
        if (weaponSkinList == null) weaponSkinList = new HashSet<>();
        return weaponSkinList;
    }

    public synchronized void addWeaponSkin(int id) {
        if (!GameData.getAvatarWeaponSkinDataMap().containsKey(id)) return;
        if (getWeaponSkinList().add(id)) {
            sendPacket(new PacketAvatarWeaponSkinDataNotify(this));
            save();
        }
    }

    @Getter private Set<Integer> personalLineList;
    @Getter @Setter private Set<Integer> rewardedLevels;
    @Getter @Setter private Set<Integer> homeRewardedLevels;
    @Getter @Setter private Set<Integer> realmList;
    @Getter @Setter private Set<Integer> seenRealmList;
    @Getter private Set<Integer> unlockedForgingBlueprints;
    @Getter private Set<Integer> unlockedCombines;
    @Getter private Set<Integer> unlockedFurniture;
    @Getter private Set<Integer> unlockedFurnitureSuite;
    @Getter private Map<Long, ExpeditionInfo> expeditionInfo;
    @Getter private Map<Integer, Integer> unlockedRecipies;
    @Getter @Setter private emu.grasscutter.game.managers.cooking.CookReceipt pendingCook;
    @Getter @Setter private emu.grasscutter.game.managers.cooking.EscoffierCookState escoffierCookState;
    @Getter @Setter private emu.grasscutter.game.combine.CombineReceipt pendingCombine;
    @Getter @Setter private emu.grasscutter.game.combine.StrongboxReceipt pendingStrongbox;
    @Getter @Setter private emu.grasscutter.game.inventory.ItemUseReceipt pendingItemUse;
    @Getter private List<ActiveForgeData> activeForges;
    @Getter private Map<Integer, ActiveCookCompoundData> activeCookCompounds;
    @Getter private Map<Integer, Integer> questGlobalVariables;

    // Trounce-domain (weekly boss) claims used this week. The 7.0.0 dungeon excel bills every
    // weekly boss as free, so without a server-side counter the domain could be looted without
    // limit; this is what caps the discounted claims and resets with the weekly reset.
    @Getter @Setter private int weeklyBossChestNum;

    @Getter private Map<Integer, Integer> openStates;
    @Getter @Setter private Map<Integer, Set<Integer>> unlockedSceneAreas;
    @Getter @Setter private Map<Integer, Set<Integer>> unlockedScenePoints;
    private Map<Integer, Set<Integer>> forceLockedScenePoints = new HashMap<>();
    @Getter @Setter private List<Integer> chatEmojiIdList;

    /**
     * Main quests marked finished for the CLIENT only, with no quest data behind them.
     *
     * <p>Region access is quest-gated, and a region released after this server's resource set was
     * cut has no quest data here - the quest system cannot finish what it does not know about, so
     * the client keeps the barrier up. These ids are replayed to the client on every login, which
     * is what makes the unlock survive a relog.
     */
    @Getter private Set<Integer> forcedFinishedQuests;

    private BeyondProgress beyondProgress;
    private BeyondCloset beyondCloset;

    public synchronized BeyondCloset getBeyondCloset() {
        if (beyondCloset == null) beyondCloset = new BeyondCloset();
        return beyondCloset;
    }

    public synchronized BeyondProgress getBeyondProgress() {
        if (beyondProgress == null) beyondProgress = new BeyondProgress();
        return beyondProgress;
    }

    /** Set the first time the opening cutscene plays, so it never plays twice. */
    @Getter @Setter private boolean playedFirstLoginCutscene;

    @Transient private long nextGuid = 0;
    @Transient @Getter @Setter private int peerId;

    // Fall damage is measured across two packets - the landing speed arrives before the landing.
    // It lives here rather than on the handler because there is one handler instance for the whole
    // server, so a shared field would let one player's plunge hurt whoever lands next.
    @Transient @Getter @Setter private float cachedLandingSpeed = 0;
    @Transient @Getter @Setter private long cachedLandingTimeMillisecond = 0;
    @Transient @Getter @Setter private boolean monitorLandingEvent = false;
    @Transient private World world;
    @Transient @Getter @Setter private HomeWorld curHomeWorld;
    @Transient @Getter @Setter private boolean hasSentInitPacketInHome;
    @Transient private Scene scene;
    // World and scene transfers are serialized without using the player monitor used by skills.
    @Transient @Getter private final Object sceneTransferLock = new Object();
    // Serialize lifecycle work without holding Player across inventory/ability callbacks.
    @Transient private final Object tickLock = new Object();
    @Transient private final Object dailyResetLock = new Object();
    @Transient @Getter private int weatherId = 0;
    @Transient @Getter private ClimateType climate = ClimateType.CLIMATE_SUNNY;
    @Transient @Getter private int areaId = 0;
    @Transient @Getter private int areaType = 0;

    @Getter private transient AvatarStorage avatars;
    @Getter private transient Inventory inventory;
    @Getter private transient FriendsList friendsList;
    @Getter private transient MailHandler mailHandler;
    @Getter private transient AbilityManager abilityManager;
    @Getter private transient QuestManager questManager;
    @Getter private transient TowerManager towerManager;
    @Getter private transient SotSManager sotsManager;
    @Getter private transient MapMarksManager mapMarksManager;
    @Getter private transient StaminaManager staminaManager;
    @Getter private transient EnergyManager energyManager;
    @Getter private transient ResinManager resinManager;
    @Getter private transient ForgingManager forgingManager;
    @Getter private transient DeforestationManager deforestationManager;
    @Getter private transient FurnitureManager furnitureManager;
    @Getter private transient BattlePassManager battlePassManager;
    @Getter private transient emu.grasscutter.game.dailytask.DailyTaskManager dailyTaskManager;
    @Getter private transient CookingManager cookingManager;
    @Getter private transient CookingCompoundManager cookingCompoundManager;
    @Getter private transient ActivityManager activityManager;
    @Getter private transient PlayerBuffManager buffManager;
    @Getter private transient PlayerProgressManager progressManager;
    @Getter private transient SatiationManager satiationManager;
    @Getter private transient TalkManager talkManager;

    @Getter @Setter private transient Position lastCheckedPosition = null;

    @Getter private transient Achievements achievements;
    private PlayerProfile playerProfile;
    @Getter private TeamManager teamManager;
    private TowerData towerData;
    @Getter private PlayerGachaInfo gachaInfo;
    private PlayerCollectionRecords collectionRecordStore;
    @Getter private ArrayList<ShopLimit> shopLimit;

    @Getter private transient GameHome home;

    @Setter private boolean moonCard;
    @Getter @Setter private Date moonCardStartTime;
    @Getter @Setter private int moonCardDuration;
    @Getter @Setter private Set<Date> moonCardGetTimes;
    private int moonCardDailyPrimogems = 90;
    @Getter private Map<String, Integer> freeProductPurchases = new HashMap<>();
    @Getter private Map<String, String> freePurchaseReceipts = new LinkedHashMap<>();

    @Transient @Getter private boolean paused;
    @Transient @Getter @Setter private Future<?> queuedTeleport;
    @Transient @Getter @Setter private int enterSceneToken;
    @Transient @Getter @Setter private SceneLoadState sceneLoadState = SceneLoadState.NONE;
    @Transient private boolean hasSentLoginPackets;
    @Transient private long nextSendPlayerLocTime = 0;
    @Getter private final transient Int2ObjectMap<EnterHomeRequest> enterHomeRequests;

    private final transient Int2ObjectMap<CoopRequest> coopRequests;
    @Getter private final transient Queue<AttackResult> attackResults;
    @Getter private final transient InvokeHandler<CombatInvokeEntry> combatInvokeHandler;
    @Getter private final transient InvokeHandler<AbilityInvokeEntry> abilityInvokeHandler;

    @Getter
    private final transient InvokeHandler<AbilityInvokeEntry> clientAbilityInitFinishHandler;

    @Getter @Setter private long springLastUsed;
    private HashMap<String, MapMark> mapMarks;
    @Getter @Setter private int nextResinRefresh;
    @Getter @Setter private int resinBuyCount;
    @Getter @Setter private int lastDailyReset;
    @Getter @Setter private int lastBirthdayMailYear;

    @Getter
    private transient MpSettingType mpSetting =
            MpSettingType.MpSettingType_MP_SETTING_ENTER_AFTER_APPLY;

    @Getter private long playerGameTime = 540000;

    @Getter private PlayerProgress playerProgress;
    @Getter private Set<Integer> activeQuestTimers;

    @Getter @Setter private ElementType mainCharacterElement = ElementType.None;

    @Getter @Setter private Map<Integer, CityInfoData> cityInfoData;
    @Getter @Setter private float phlogistonValue;

    @Deprecated
    @SuppressWarnings({"rawtypes", "unchecked"})
    public Player() {
        this.inventory = new Inventory(this);
        this.avatars = new AvatarStorage(this);
        this.friendsList = new FriendsList(this);
        this.mailHandler = new MailHandler(this);
        this.towerManager = new TowerManager(this);
        this.abilityManager = new AbilityManager(this);
        this.deforestationManager = new DeforestationManager(this);
        this.questManager = new QuestManager(this);
        this.buffManager = new PlayerBuffManager(this);
        this.position = new Position(GameConstants.START_POSITION);
        this.prevPos = new Position();
        this.prevPosForHome = Position.ZERO;
        this.rotation = new Position(0, 307, 0);
        this.sceneId = 3;
        this.regionId = 1;
        this.properties = new HashMap<>();
        for (PlayerProperty prop : PlayerProperty.values()) {
            if (prop.getId() < 10000) {
                continue;
            }
            this.properties.put(prop.getId(), 0);
        }

        this.gachaInfo = new PlayerGachaInfo();
        this.nameCardList = new HashSet<>();
        this.flyCloakList = new HashSet<>();
        this.traceEffectList = new HashSet<>();
        this.costumeList = new HashSet<>();
        this.personalLineList = new HashSet<>();
        this.towerData = new TowerData();
        this.collectionRecordStore = new PlayerCollectionRecords();
        this.unlockedForgingBlueprints = new HashSet<>();
        this.unlockedCombines = new HashSet<>();
        this.unlockedFurniture = new HashSet<>();
        this.unlockedFurnitureSuite = new HashSet<>();
        this.activeCookCompounds = new HashMap<>();
        this.activeForges = new ArrayList<>();
        this.unlockedRecipies = new HashMap<>();
        this.questGlobalVariables = new HashMap<>();
        this.openStates = new HashMap<>();
        this.sceneTags = new HashMap<>();
        this.unlockedSceneAreas = new HashMap<>();
        this.unlockedScenePoints = new HashMap<>();
        this.forcedFinishedQuests = new HashSet<>();
        this.chatEmojiIdList = new ArrayList<>();
        this.playerProgress = new PlayerProgress();
        this.activeQuestTimers = new HashSet<>();
        this.cityInfoData = new HashMap<>();

        this.attackResults = new LinkedBlockingQueue<>();
        this.coopRequests = new Int2ObjectOpenHashMap<>();
        this.enterHomeRequests = new Int2ObjectOpenHashMap<>();
        this.combatInvokeHandler = new InvokeHandler(PacketCombatInvocationsNotify.class);
        this.abilityInvokeHandler = new InvokeHandler(PacketAbilityInvocationsNotify.class);
        this.clientAbilityInitFinishHandler =
                new InvokeHandler(PacketClientAbilityInitFinishNotify.class);

        this.birthday = new PlayerBirthday();
        this.rewardedLevels = new HashSet<>();
        this.homeRewardedLevels = new HashSet<>();
        this.seenRealmList = new HashSet<>();
        this.moonCardGetTimes = new HashSet<>();
        this.codex = new PlayerCodex(this);
        this.progressManager = new PlayerProgressManager(this);
        this.shopLimit = new ArrayList<>();
        this.expeditionInfo = new java.util.concurrent.ConcurrentHashMap<>();
        this.mapMarksManager = new MapMarksManager(this);
        this.staminaManager = new StaminaManager(this);
        this.sotsManager = new SotSManager(this);
        this.energyManager = new EnergyManager(this);
        this.resinManager = new ResinManager(this);
        this.forgingManager = new ForgingManager(this);
        this.progressManager = new PlayerProgressManager(this);
        this.furnitureManager = new FurnitureManager(this);
        this.cookingManager = new CookingManager(this);
        this.cookingCompoundManager = new CookingCompoundManager(this);
        this.satiationManager = new SatiationManager(this);
        this.talkManager = new TalkManager(this);
        setPhlogistonValue(100);
    }

    public Player(GameSession session) {
        this();

        this.account = session.getAccount();
        this.accountId = this.getAccount().getId();
        this.session = session;
        this.nickname = "Traveler";
        this.signature = "";
        this.teamManager = new TeamManager(this);
        this.birthday = new PlayerBirthday();
        this.codex = new PlayerCodex(this);

        this.applyProperties();
        this.applyStartingSceneTags();
        this.getFlyCloakList().add(140001);
        this.getNameCardList().add(210001);
        setPhlogistonValue(100);
        for (int t = 0; t < 20; t++) {
            this.getTraceEffectList().add(215001 + t);
        }
        this.mapMarksManager = new MapMarksManager(this);
        this.staminaManager = new StaminaManager(this);
        this.sotsManager = new SotSManager(this);
        this.energyManager = new EnergyManager(this);
        this.resinManager = new ResinManager(this);
        this.deforestationManager = new DeforestationManager(this);
        this.forgingManager = new ForgingManager(this);
        this.progressManager = new PlayerProgressManager(this);
        this.furnitureManager = new FurnitureManager(this);
        this.cookingManager = new CookingManager(this);
        this.cookingCompoundManager = new CookingCompoundManager(this);
        this.satiationManager = new SatiationManager(this);
    }

    @Override
    public Player getPlayer() {
        return this;
    }

    public float addPhlogistonValue(float amount) {
        Phlogiston.change(this, amount);
        return getPhlogistonValue();
    }

    public void updatePlayerGameTime(long gameTime) {
        if (this.playerGameTime == gameTime) return;

        this.playerGameTime = gameTime;

        var world = this.getWorld();
        if (world != null && world.getHost() == this) {
            world.changeTime(gameTime);
        }

        this.save();
    }

    public int getUid() {
        return id;
    }

    public void setUid(int id) {
        this.id = id;
    }

    public long getNextGameGuid() {
        long nextId = ++this.nextGuid;
        return ((long) this.getUid() << 32) + nextId;
    }

    public Account getAccount() {
        var cached = this.account;
        if (cached != null) return cached;
        var refreshed = refreshAccount();
        return refreshed != null ? refreshed : this.account;
    }

    public synchronized void setAccount(Account account) {
        this.account = account;
        accountRefreshSequence++;
    }

    /** Sensitive reads use a fresh snapshot; a late read cannot replace a newer cache or session. */
    public Account refreshAccount() {
        final String id;
        final GameSession attached;
        final Account attachedAccount;
        final long request;
        synchronized (this) {
            id = this.accountId;
            attached = this.session;
            attachedAccount = attached == null ? null : attached.getAccount();
            request = ++accountRefreshSequence;
        }
        var lookup = AccountLookup.capture();
        final Account fresh;
        try {
            fresh = lookup.byId(id);
        } catch (RuntimeException unavailable) {
            return null;
        }
        synchronized (this) {
            if (request != accountRefreshSequence || !java.util.Objects.equals(id, accountId)
                    || attached != session || !lookup.isCurrent()
                    || attached != null && attached.getAccount() != attachedAccount) return null;
            if (fresh == null) return null;
            this.account = fresh;
            if (attached != null && attached.getPlayer() == this) attached.setAccount(fresh);
            return fresh;
        }
    }

    public String getSessionKey() {
        var fresh = refreshAccount();
        if (fresh == null || fresh.isBanActive()) return null;
        var key = fresh.getSessionKey();
        return key == null || key.isBlank() ? null : key;
    }

    public boolean isOnline() {
        return this.getSession() != null && this.getSession().isActive();
    }

    public GameServer getServer() {
        return this.getSession().getServer();
    }

    public synchronized World getWorld() {
        return this.world;
    }

    public synchronized void setWorld(World world) {
        this.world = world;
    }

    public synchronized Scene getScene() {
        return scene;
    }

    public synchronized void setScene(Scene scene) {
        this.scene = scene;
    }

    public synchronized void setClimate(ClimateType climate) {
        this.climate = climate;
        this.session.send(new PacketSceneAreaWeatherNotify(this));
    }

    public synchronized void setWeather(int weather) {
        this.setWeather(weather, ClimateType.CLIMATE_NONE);
    }

    public synchronized void setWeather(int weatherId, ClimateType climate) {

        if (climate == ClimateType.CLIMATE_NONE) {
            WeatherData w = GameData.getWeatherDataMap().get(weatherId);
            if (w != null) {
                climate = w.getDefaultClimate();
            }
        }
        this.weatherId = weatherId;
        this.climate = climate;
        this.session.send(new PacketSceneAreaWeatherNotify(this));
    }

    public void setArea(int areaId, int areaType) {
        this.areaId = areaId;
        this.areaType = areaType;

        var event = new PlayerEnterAreaEvent(this);
        event.call();
    }

    public void setNickname(String nickName) {
        this.nickname = nickName;
        this.updateProfile();
    }

    public void setHeadImage(int picture) {
        this.headImage = picture;
        getProfileCosmetics().resetPicture();
        this.updateProfile();
        this.save();
    }

    public void setSignature(String signature) {
        this.signature = signature;
        this.updateProfile();
    }

    public void addRealmList(int realmId) {
        if (this.realmList == null) {
            this.realmList = new HashSet<>();
        } else if (this.realmList.contains(realmId)) {
            return;
        }
        this.realmList.add(realmId);

        if (realmId > 3) {
            this.sendPacket(new PacketHomeModuleUnlockNotify(realmId));
            this.getHome().onClaimReward(this);
        }
    }

    public void addSeenRealmList(int seenId) {
        if (this.seenRealmList == null) {
            this.seenRealmList = new HashSet<>();
        } else if (this.seenRealmList.contains(seenId)) {
            return;
        }
        this.seenRealmList.add(seenId);
    }

    public Optional<GameHome> tryGetHome() {
        if (this.isOnline()) {
            return Optional.ofNullable(this.home);
        }

        if (GameHome.doesHomeExist(this.getUid())) {
            this.home = GameHome.getByUid(this.getUid());
        }

        return Optional.ofNullable(this.home);
    }

    public int getExpeditionLimit() {
        final int CONST_VALUE_EXPEDITION_INIT_LIMIT = 2;
        int expeditionLimit = CONST_VALUE_EXPEDITION_INIT_LIMIT;
        var levelMap = GameData.getPlayerLevelDataMap();
        for (int i = 1; i <= this.getLevel(); i++) {
            var data = levelMap.get(i);
            if (data != null) expeditionLimit += data.getExpeditionLimitAdd();
        }
        return expeditionLimit;
    }

    public Set<Integer> getUnlockedSceneAreas(int sceneId) {
        return this.unlockedSceneAreas.computeIfAbsent(sceneId, i -> new CopyOnWriteArraySet<>());
    }

    public Set<Integer> getUnlockedScenePoints(int sceneId) {
        return this.unlockedScenePoints.computeIfAbsent(sceneId, i -> new CopyOnWriteArraySet<>());
    }

    /** Quest locks do not erase permanent exploration progress. Legacy records may omit this map. */
    public synchronized Set<Integer> getForceLockedScenePoints(int sceneId) {
        if (forceLockedScenePoints == null) forceLockedScenePoints = new HashMap<>();
        return forceLockedScenePoints.computeIfAbsent(
                sceneId, ignored -> new CopyOnWriteArraySet<>());
    }

    public synchronized boolean isScenePointForceLocked(int sceneId, int pointId) {
        if (forceLockedScenePoints == null) return false;
        var points = forceLockedScenePoints.get(sceneId);
        return points != null && points.contains(pointId);
    }

    public int getLevel() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_LEVEL);
    }

    public boolean setLevel(int level) {
        if (this.getLevel() == level) {
            return true;
        }

        if (this.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, level)) {

            this.updateWorldLevel();
            this.updateProfile();

            this.getProgressManager().tryUnlockOpenStates();
            InvestigationHandbook.refreshAndNotify(this);
            this.getQuestManager().queueEvent(QuestContent.QUEST_CONTENT_PLAYER_LEVEL_UP, level);
            this.getQuestManager()
                    .queueEvent(QuestCond.QUEST_COND_PLAYER_LEVEL_EQUAL_GREATER, level);

            return true;
        }
        return false;
    }

    public int getExp() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_EXP);
    }

    public int getWorldLevel() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_WORLD_LEVEL);
    }

    public boolean setWorldLevel(int level) {
        if (this.setProperty(PlayerProperty.PROP_PLAYER_WORLD_LEVEL, level)) {
            if (this.world.getHost() == this) this.world.setWorldLevel(level);
            this.updateProfile();
            return true;
        }
        return false;
    }

    public int getForgePoints() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_FORGE_POINT);
    }

    public boolean setForgePoints(int value) {
        if (value == this.getForgePoints()) {
            return true;
        }

        return this.setProperty(PlayerProperty.PROP_PLAYER_FORGE_POINT, value);
    }

    private void applyProperties() {
        var withQuesting = GAME_OPTIONS.questing.enabled;

        this.setOrFetch(PlayerProperty.PROP_PLAYER_LEVEL, 1);
        this.setOrFetch(PlayerProperty.PROP_IS_SPRING_AUTO_USE, 1);
        this.setOrFetch(PlayerProperty.PROP_SPRING_AUTO_USE_PERCENT, 50);
        this.setOrFetch(PlayerProperty.PROP_IS_FLYABLE, withQuesting ? 0 : 1);
        this.setOrFetch(PlayerProperty.PROP_PLAYER_CAN_DIVE, withQuesting ? 0 : 1);
        this.setOrFetch(PlayerProperty.PROP_IS_TRANSFERABLE, 1);
        this.setOrFetch(PlayerProperty.PROP_MAX_STAMINA, withQuesting ? 10000 : 24000);
        this.setOrFetch(PlayerProperty.PROP_DIVE_MAX_STAMINA, withQuesting ? 10000 : 0);
        this.setOrFetch(PlayerProperty.PROP_PLAYER_RESIN, 200);
        this.setOrFetch(PlayerProperty.PROP_PLAYER_BEYOND_LEVEL, 1);

        this.setProperty(PlayerProperty.PROP_PHLOGISTON_ENABLE, 1);

        this.setProperty(
                PlayerProperty.PROP_CUR_PERSIST_STAMINA,
                this.getProperty(PlayerProperty.PROP_MAX_STAMINA));
        this.setProperty(
                PlayerProperty.PROP_DIVE_CUR_STAMINA,
                this.getProperty(PlayerProperty.PROP_DIVE_MAX_STAMINA));
        this.setProperty(
                PlayerProperty.PROP_CUR_PHLOGISTON,
                this.getProperty(PlayerProperty.PROP_PHLOGISTON_MAX_VALUE));
    }

    private void applyStartingSceneTags() {
        GameData.getSceneTagDataMap().values().stream()
                .filter(sceneTag -> sceneTag.isDefaultValid())
                .forEach(
                        sceneTag -> {
                            if (this.getSceneTags().get(sceneTag.getSceneId()) == null) {
                                this.getSceneTags().put(sceneTag.getSceneId(), new HashSet<>());
                            }
                            this.getSceneTags().get(sceneTag.getSceneId()).add(sceneTag.getId());
                        });
    }

    private void setOrFetch(PlayerProperty property, int defaultValue) {
        var exists = this.properties.containsKey(property.getId());
        if (exists) exists = this.getProperty(property) != 0;
        this.setProperty(property, exists ? this.getProperty(property) : defaultValue, false);
    }

    public int getPrimogems() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_HCOIN);
    }

    public boolean setPrimogems(int primogem) {
        return this.setProperty(PlayerProperty.PROP_PLAYER_HCOIN, primogem);
    }

    public int getMora() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_SCOIN);
    }

    public boolean setMora(int mora) {
        return this.setProperty(PlayerProperty.PROP_PLAYER_SCOIN, mora);
    }

    public int getCrystals() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_MCOIN);
    }

    public boolean setCrystals(int crystals) {
        return this.setProperty(PlayerProperty.PROP_PLAYER_MCOIN, crystals);
    }

    public int getHomeCoin() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_HOME_COIN);
    }

    public boolean setHomeCoin(int coin) {
        return this.setProperty(PlayerProperty.PROP_PLAYER_HOME_COIN, coin);
    }

    private int getExpRequired(int level) {
        PlayerLevelData levelData = GameData.getPlayerLevelDataMap().get(level);
        return levelData != null ? levelData.getExp() : 0;
    }

    private float getExpModifier() {
        return GAME_OPTIONS.rates.adventureExp;
    }

    public void earnExp(int exp) {
        addExpDirectly((int) (exp * getExpModifier()));
    }

    public void addExpDirectly(int gain) {
        int level = getLevel();
        int exp = getExp();
        int reqExp = getExpRequired(level);

        exp += gain;

        while (exp >= reqExp && reqExp > 0) {
            exp -= reqExp;
            level += 1;
            reqExp = getExpRequired(level);

            this.setLevel(level);
        }

        this.setProperty(PlayerProperty.PROP_PLAYER_EXP, exp);
    }

    private void updateWorldLevel() {
        int currentWorldLevel = this.getWorldLevel();
        int currentLevel = this.getLevel();

        int newWorldLevel =
                (currentLevel >= 58)
                        ? 9
                        : (currentLevel >= 55)
                                ? 8
                                : (currentLevel >= 50)
                                        ? 7
                                        : (currentLevel >= 45)
                                                ? 6
                                                : (currentLevel >= 40)
                                                        ? 5
                                                        : (currentLevel >= 35)
                                                                ? 4
                                                                : (currentLevel >= 30)
                                                                        ? 3
                                                                        : (currentLevel >= 25)
                                                                                ? 2
                                                                                : (currentLevel
                                                                                                >= 20)
                                                                                        ? 1
                                                                                        : 0;

        if (newWorldLevel != currentWorldLevel) {
            this.setWorldLevel(newWorldLevel);
        }
    }

    private void updateProfile() {
        getProfile().syncWithCharacter(this);
    }

    public boolean isFirstLoginEnterScene() {
        return !this.hasSentLoginPackets;
    }

    public TowerData getTowerData() {
        if (towerData == null) {

            towerData = new TowerData();
        }
        return towerData;
    }

    public void onEnterRegion(SceneRegion region) {
        var enterRegionName = "ENTER_REGION_" + region.config_id;
        this.getQuestManager()
                .forEachActiveQuest(
                        quest -> {
                            if (quest.getTriggerData() != null
                                    && quest.getTriggers().containsKey(enterRegionName)
                                    && region.getGroupId()
                                            == quest.getTriggerData()
                                                    .get(enterRegionName)
                                                    .getGroupId()) {

                                if (!Boolean.TRUE.equals(
                                        quest.getTriggers().put(enterRegionName, true))) {
                                    this.getSession()
                                            .send(new PacketServerCondMeetQuestListUpdateNotify(List.of(quest)));
                                    this.getQuestManager()
                                            .queueEvent(
                                                    QuestContent.QUEST_CONTENT_TRIGGER_FIRE,
                                                    quest.getTriggerData()
                                                            .get(enterRegionName)
                                                            .getId(),
                                                    0);
                                }
                            }
                        });
    }

    public void onLeaveRegion(SceneRegion region) {
        var leaveRegionName = "LEAVE_REGION_" + region.config_id;
        this.getQuestManager()
                .forEachActiveQuest(
                        quest -> {
                            if (quest.getTriggers().containsKey(leaveRegionName)
                                    && region.getGroupId()
                                            == quest.getTriggerData()
                                                    .get(leaveRegionName)
                                                    .getGroupId()) {

                                if (!Boolean.TRUE.equals(
                                        quest.getTriggers().put(leaveRegionName, true))) {
                                    this.getSession()
                                            .send(new PacketServerCondMeetQuestListUpdateNotify(List.of(quest)));
                                    this.getQuestManager()
                                            .queueEvent(
                                                    QuestContent.QUEST_CONTENT_TRIGGER_FIRE,
                                                    quest.getTriggerData()
                                                            .get(leaveRegionName)
                                                            .getId(),
                                                    0);
                                }
                            }
                        });
    }

    public PlayerProfile getProfile() {
        if (this.playerProfile == null) {
            this.playerProfile = new PlayerProfile(this);
        }
        return playerProfile;
    }

    public boolean setProperty(PlayerProperty prop, boolean value) {
        return setPropertyWithSanityCheck(prop, value ? 1 : 0, true);
    }

    public boolean setProperty(PlayerProperty prop, int value) {
        return setPropertyWithSanityCheck(prop, value, true);
    }

    public boolean setProperty(PlayerProperty prop, int value, boolean sendPacket) {
        return setPropertyWithSanityCheck(prop, value, sendPacket);
    }

    public int getProperty(PlayerProperty prop) {
        return getProperties().get(prop.getId());
    }

    public synchronized Int2ObjectMap<CoopRequest> getCoopRequests() {
        return coopRequests;
    }

    public void setNameCardId(int nameCardId) {
        this.nameCardId = nameCardId;
        this.updateProfile();
    }

    public void setMainCharacterId(int mainCharacterId) {
        if (this.mainCharacterId != 0) {
            return;
        }
        this.mainCharacterId = mainCharacterId;
    }

    public int getClientTime() {
        return session.getClientTime();
    }

    public long getLastPingTime() {
        return session.getLastPingTime();
    }

    public emu.grasscutter.server.game.PlayerTimeClock.Snapshot getPlayerTimeSnapshot() {
        return session == null
                ? new emu.grasscutter.server.game.PlayerTimeClock.Snapshot(0, isPaused())
                : session.getPlayerTimeSnapshot();
    }

    public long getPlayerTimeMs() {
        return getPlayerTimeSnapshot().playerTime();
    }

    public void setPaused(boolean newPauseState) {
        var oldPauseState = this.paused;
        if (session != null) session.setPlayerTimePaused(newPauseState);
        this.paused = newPauseState;

        if (newPauseState && !oldPauseState) {
            this.onPause();
        } else if (oldPauseState && !newPauseState) {
            this.onUnpause();
        }
        if (session != null && oldPauseState != newPauseState)
            sendPacket(new PacketPlayerTimeNotify(this));
    }

    public boolean isInMultiplayer() {
        return this.getWorld() != null && this.getWorld().isMultiplayer();
    }

    /** The same 04:00 Asia/Shanghai day boundary in development and Docker. */
    protected LocalDate moonCardToday() {
        return GameCalendar.resetDay(Instant.now());
    }

    private static Date moonCardDate(LocalDate day) {
        return Date.from(day.atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant());
    }

    public boolean inMoonCard() {
        return moonCard && getMoonCardRemainDays() > 0;
    }

    public void addMoonCardDays(int days) {
        this.moonCardDuration += days;
    }

    public int getMoonCardRemainDays() {
        return getMoonCardRemainDays(moonCardToday());
    }

    private int getMoonCardRemainDays(LocalDate today) {
        if (!moonCard || moonCardStartTime == null) return 0;
        var start = moonCardStartTime.toInstant().atZone(ZoneId.of("Asia/Shanghai")).toLocalDate();
        return Math.max(
                0,
                (int)
                        java.time.temporal.ChronoUnit.DAYS.between(
                                today, start.plusDays(moonCardDuration)));
    }

    public boolean rechargeMoonCard() {
        return rechargeMoonCard(30, 300, 90, 180);
    }

    public boolean rechargeMoonCard(
            int days, int crystals, int dailyPrimogems, int maxDays) {
        synchronized (getInventory()) {
            return rechargeMoonCardLocked(days, crystals, dailyPrimogems, maxDays);
        }
    }

    private boolean rechargeMoonCardLocked(
            int days, int crystals, int dailyPrimogems, int maxDays) {
        int remain = getMoonCardRemainDays();
        if (days <= 0
                || crystals < 0
                || dailyPrimogems <= 0
                || (long) remain + days > maxDays
                || (long) getCrystals() + crystals > Integer.MAX_VALUE) return false;
        if (!getInventory().addItem(new GameItem(203, crystals))) return false;
        synchronized (this) {
            // PlayerSaveGuard snapshots these fields under the Player monitor.
            moonCard = true;
            moonCardStartTime = moonCardDate(moonCardToday());
            moonCardDuration = remain + days;
            moonCardDailyPrimogems = dailyPrimogems;
        }
        getTodayMoonCard();
        save();
        return true;
    }

    public void getTodayMoonCard() {
        getTodayMoonCard(moonCardToday());
    }

    private void getTodayMoonCard(LocalDate rewardDay) {
        synchronized (getInventory()) {
            claimMoonCardLocked(rewardDay);
        }
    }

    private void claimMoonCardLocked(LocalDate rewardDay) {
        if (!moonCard) return;
        int remaining = getMoonCardRemainDays(rewardDay);
        if (remaining == 0) {
            synchronized (this) { moonCard = false; }
            save();
            return;
        }
        synchronized (this) {
            if (moonCardGetTimes == null) moonCardGetTimes = new HashSet<>();
        }
        Date today = moonCardDate(rewardDay);
        // Existing saves used JVM-local midnight. Compare calendar days to preserve old claims.
        if (moonCardGetTimes.stream()
                .anyMatch(
                        d ->
                                d.toInstant()
                                        .atZone(ZoneId.of("Asia/Shanghai"))
                                        .toLocalDate()
                                        .equals(rewardDay))) return;
        int reward = moonCardDailyPrimogems > 0 ? moonCardDailyPrimogems : 90;
        if ((long) getPrimogems() + reward > Integer.MAX_VALUE) return;
        if (!getInventory().addItem(new GameItem(201, reward), ActionReason.BlessingRedeemReward))
            return;
        synchronized (this) {
            moonCardGetTimes.clear();
            moonCardGetTimes.add(today);
        }
        save();
        sendPacket(new PacketCardProductRewardNotify(remaining, reward));
    }

    public void addExpeditionInfo(long avatarGuid, int expId, int hourTime, int startTime) {
        ExpeditionInfo exp = new ExpeditionInfo();
        exp.setExpId(expId);
        exp.setHourTime(hourTime);
        exp.setState(1);
        exp.setStartTime(startTime);
        expeditionInfo.put(avatarGuid, exp);
    }

    public void removeExpeditionInfo(long avatarGuid) {
        expeditionInfo.remove(avatarGuid);
    }

    public ExpeditionInfo getExpeditionInfo(long avatarGuid) {
        return expeditionInfo.get(avatarGuid);
    }

    public ShopLimit getGoodsLimit(int goodsId) {
        Optional<ShopLimit> shopLimit =
                this.shopLimit.stream().filter(x -> x.getShopGoodId() == goodsId).findFirst();
        if (shopLimit.isEmpty()) return null;
        return shopLimit.get();
    }

    public void addShopLimit(int goodsId, int boughtCount, int nextRefreshTime) {
        ShopLimit target = getGoodsLimit(goodsId);
        if (target != null) {
            target.setHasBought(target.getHasBought() + boughtCount);
            target.setHasBoughtInPeriod(target.getHasBoughtInPeriod() + boughtCount);
            target.setNextRefreshTime(nextRefreshTime);
        } else {
            ShopLimit sl = new ShopLimit();
            sl.setShopGoodId(goodsId);
            sl.setHasBought(boughtCount);
            sl.setHasBoughtInPeriod(boughtCount);
            sl.setNextRefreshTime(nextRefreshTime);
            getShopLimit().add(sl);
        }
        this.save();
    }

    public boolean hasSentLoginPackets() {
        return hasSentLoginPackets;
    }

    public void addAvatar(Avatar avatar, boolean addToCurrentTeam) {
        boolean result = getAvatars().addAvatar(avatar);

        if (result) {

            getAvatars().addStartingWeapon(avatar);

            if (hasSentLoginPackets()) {

                avatar.recalcStats();

                sendPacket(
                        new PacketAvatarAddNotify(
                                avatar,
                                addToCurrentTeam
                                        && this.getTeamManager().canAddAvatarToCurrentTeam()));
                if (addToCurrentTeam) {

                    this.getTeamManager().addAvatarToCurrentTeam(avatar);
                }
            }

            new PlayerObtainAvatarEvent(this.getPlayer(), avatar).call();
        } else {

        }
    }

    public void addAvatar(Avatar avatar) {
        addAvatar(avatar, true);
    }

    public void addAvatar(int avatarId) {

        addAvatar(new Avatar(avatarId), true);
    }

    public void addFlycloak(int flycloakId) {
        this.getFlyCloakList().add(flycloakId);
        this.sendPacket(new PacketAvatarGainFlycloakNotify(flycloakId));
    }

    public void addCostume(int costumeId) {
        this.getCostumeList().add(costumeId);
        this.sendPacket(new PacketAvatarGainCostumeNotify(costumeId));
    }

    public void addTraceEffect(int traceEffectId) {
        this.getTraceEffectList().add(traceEffectId);
        this.sendPacket(new PacketAvatarGainTraceEffectNotify(traceEffectId));
        this.save();
    }

    public int getCostumeFrom(int avatarId) {
        var avatars = this.getAvatars();
        avatars.loadFromDatabase();
        var avatar = avatars.getAvatarById(avatarId);
        return avatar == null ? 0 : avatar.getCostume();
    }

    public void addPersonalLine(int personalLineId) {
        this.getPersonalLineList().add(personalLineId);
        session.getPlayer()
                .getQuestManager()
                .queueEvent(QuestCond.QUEST_COND_PERSONAL_LINE_UNLOCK, personalLineId);
    }

    public void addNameCard(int nameCardId) {
        this.getNameCardList().add(nameCardId);
        this.sendPacket(new PacketUnlockNameCardNotify(nameCardId));
    }

    public void setNameCard(int nameCardId) {
        if (!this.getNameCardList().contains(nameCardId)) {
            return;
        }

        this.setNameCardId(nameCardId);

        this.sendPacket(new PacketSetNameCardRsp(nameCardId));
    }

    public void dropMessage(Object message) {
        this.getServer().getChatSystem().sendPrivateMessageFromServer(getUid(), message.toString());
    }

    public void sendMessage(Player sender, Object message) {
        this.getServer()
                .getChatSystem()
                .sendPrivateMessage(sender, this.getUid(), message.toString());
    }

    public List<Mail> getAllMail() {
        return this.getMailHandler().getMail();
    }

    public void sendMail(Mail message) {
        this.getMailHandler().sendMail(message);
    }

    public boolean deleteMail(int mailId) {
        return this.getMailHandler().deleteMail(mailId);
    }

    public Mail getMail(int index) {
        return this.getMailHandler().getMailById(index);
    }

    public int getMailId(Mail message) {
        return this.getMailHandler().getMailIndex(message);
    }

    public boolean replaceMailByIndex(int index, Mail message) {
        return this.getMailHandler().replaceMailByIndex(index, message);
    }

    public void interactWith(int gadgetEntityId, GadgetInteractReq interactReq) {
        GameEntity target = getScene().getEntityById(gadgetEntityId);

        if (target == null) {
            return;
        }

        target.onInteract(this, interactReq);
    }

    public void onPause() {
        getStaminaManager().stopSustainedStaminaHandler();
    }

    public void onUnpause() {
        getStaminaManager().startSustainedStaminaHandler();
    }

    public void sendPacket(BasePacket packet) {
        this.getSession().send(packet);
    }

    public OnlinePlayerInfo getOnlinePlayerInfo() {
        OnlinePlayerInfo.Builder onlineInfo =
                OnlinePlayerInfo.newBuilder()
                        .setUid(this.getUid())
                        .setNickname(this.getNickname())
                        .setPlayerLevel(this.getLevel())
                        .setMpSettingType(this.getMpSetting())
                        .setNameCardId(this.getNameCardId())
                        .setSignature(this.getSignature())
                        .setProfilePicture(this.getProfilePicture());

        if (this.getWorld() != null) {
            onlineInfo.setCurPlayerNumInWorld(getWorld().getPlayerCount());
        } else {
            onlineInfo.setCurPlayerNumInWorld(1);
        }

        return onlineInfo.build();
    }

    public void setBirthday(int d, int m) {
        this.birthday = new PlayerBirthday(d, m);
        this.updateProfile();
    }

    public boolean hasBirthday() {
        return this.birthday.getDay() > 0;
    }

    public SocialDetail.Builder getSocialDetail() {
        List<SocialShowAvatarInfoOuterClass.SocialShowAvatarInfo> socialShowAvatarInfoList =
                new ArrayList<>();
        if (this.isOnline()) {
            if (this.getShowAvatarList() != null) {
                for (int avatarId : this.getShowAvatarList()) {
                    socialShowAvatarInfoList.add(
                            socialShowAvatarInfoList.size(),
                            SocialShowAvatarInfoOuterClass.SocialShowAvatarInfo.newBuilder()
                                    .setAvatarId(avatarId)
                                    .setLevel(getAvatars().getAvatarById(avatarId).getLevel())
                                    .setCostumeId(getAvatars().getAvatarById(avatarId).getCostume())
                                    .build());
                }
            }
        } else {
            List<Integer> showAvatarList = DatabaseHelper.getPlayerByUid(id).getShowAvatarList();
            AvatarStorage avatars = DatabaseHelper.getPlayerByUid(id).getAvatars();
            avatars.loadFromDatabase();
            if (showAvatarList != null) {
                for (int avatarId : showAvatarList) {
                    socialShowAvatarInfoList.add(
                            socialShowAvatarInfoList.size(),
                            SocialShowAvatarInfoOuterClass.SocialShowAvatarInfo.newBuilder()
                                    .setAvatarId(avatarId)
                                    .setLevel(avatars.getAvatarById(avatarId).getLevel())
                                    .setCostumeId(avatars.getAvatarById(avatarId).getCostume())
                                    .build());
                }
            }
        }

        return SocialDetail.newBuilder()
                .setUid(this.getUid())
                .setProfilePicture(this.getProfilePicture())
                .setNickname(this.getNickname())
                .setSignature(this.getSignature())
                .setLevel(this.getLevel())
                .setBirthday(this.getBirthday().getFilledProtoWhenNotEmpty())
                .setWorldLevel(this.getWorldLevel())
                .setNameCardId(this.getNameCardId())
                .setIsShowAvatar(this.isShowAvatars())
                .addAllShowAvatarInfoList(socialShowAvatarInfoList)
                .addAllShowNameCardIdList(this.getShowNameCardInfoList())
                .setFinishAchievementNum(this.getFinishedAchievementNum())
                .setFriendEnterHomeOptionValue(
                        this.getHome() == null ? 0 : this.getHome().getEnterHomeOption());
    }

    public int getFinishedAchievementNum() {
        return Achievements.getByPlayer(this).getFinishedAchievementNum();
    }

    public List<ShowAvatarInfoOuterClass.ShowAvatarInfo> getShowAvatarInfoList() {
        List<ShowAvatarInfoOuterClass.ShowAvatarInfo> showAvatarInfoList = new ArrayList<>();

        Player player;
        boolean shouldRecalc;
        if (this.isOnline()) {
            player = this;
            shouldRecalc = false;
        } else {
            player = DatabaseHelper.getPlayerByUid(id);
            player.getAvatars().loadFromDatabase();
            player.getInventory().loadFromDatabase();
            shouldRecalc = true;
        }

        List<Integer> showAvatarList = player.getShowAvatarList();
        AvatarStorage avatars = player.getAvatars();
        if (showAvatarList != null) {
            for (int avatarId : showAvatarList) {
                Avatar avatar = avatars.getAvatarById(avatarId);
                if (shouldRecalc) {
                    avatar.recalcStats();
                }
                showAvatarInfoList.add(avatar.toShowAvatarInfoProto());
            }
        }
        return showAvatarInfoList;
    }

    public List<Integer> getShowNameCardInfoList() {
        List<Integer> info = this.getShowNameCardList();
        return info == null ? new ArrayList<>() : info;
    }

    public PlayerWorldLocationInfoOuterClass.PlayerWorldLocationInfo getWorldPlayerLocationInfo() {
        return PlayerWorldLocationInfoOuterClass.PlayerWorldLocationInfo.newBuilder()
                .setSceneId(this.getSceneId())
                .setPlayerLoc(this.getPlayerLocationInfo())
                .build();
    }

    public PlayerLocationInfo getPlayerLocationInfo() {
        return PlayerLocationInfo.newBuilder()
                .setUid(this.getUid())
                .setPos(this.getPosition().toProto())
                .setRot(this.getRotation().toProto())
                .build();
    }

    /** Loaded the same way the battle pass is, since both are per player and persisted. */
    public void loadDailyTaskManager() {
        if (this.dailyTaskManager != null) return;
        this.dailyTaskManager = DatabaseHelper.loadDailyTaskManager(this);
    }

    public void loadBattlePassManager() {
        if (this.battlePassManager != null) return;
        this.battlePassManager = DatabaseHelper.loadBattlePass(this);
        this.battlePassManager.synchronizeSchedule();
        this.battlePassManager
                .getMissions()
                .values()
                .removeIf(mission -> mission.getData() == null);
    }

    public PlayerCollectionRecords getCollectionRecordStore() {
        if (this.collectionRecordStore == null) {
            this.collectionRecordStore = new PlayerCollectionRecords();
        }
        return collectionRecordStore;
    }

    public Map<String, MapMark> getMapMarks() {
        if (this.mapMarks == null) {
            this.mapMarks = new HashMap<String, MapMark>();
        }
        return mapMarks;
    }

    private boolean expireCoopRequest(CoopRequest req) {
        if (!req.isExpired()) return false;
        req.getRequester()
                .sendPacket(
                        new PacketPlayerApplyEnterMpResultNotify(
                                this, false, ReasonOuterClass.Reason.Reason_SYSTEM_JUDGE));
        return true;
    }

    private boolean expireEnterHomeRequest(EnterHomeRequest req) {
        return this.expireEnterHomeRequest(req, false);
    }

    private boolean expireEnterHomeRequest(EnterHomeRequest req, boolean force) {
        if (!req.isExpired() && !force) return false;
        req.getRequester()
                .sendPacket(
                        new PacketPlayerApplyEnterHomeResultNotify(
                                this.getUid(),
                                this.getNickname(),
                                false,
                                PlayerApplyEnterHomeResultNotifyOuterClass
                                        .PlayerApplyEnterHomeResultNotify.Reason.SYSTEM_JUDGE));
        req.getRequester().sendPacket(new PacketTryEnterHomeRsp());
        return true;
    }

    public void onTick() {
        synchronized (tickLock) {
            tickPlayer();
        }
    }

    private void tickPlayer() {

        long pingAge = System.currentTimeMillis() - this.getLastPingTime();
        if (pingAge > 60000) {
            this.getSession().close();
            return;
        }

        this.getCoopRequests().values().removeIf(this::expireCoopRequest);

        this.getEnterHomeRequests().values().removeIf(this::expireEnterHomeRequest);

        this.getBuffManager().onTick();
        this.getSotsManager().onTick(System.currentTimeMillis());

        if (this.getWorld() != null) {

            this.sendPacket(new PacketWorldPlayerRTTNotify(this.getWorld()));

            long time = System.currentTimeMillis();
            if (this.getWorld().isMultiplayer()
                    && this.getScene() != null
                    && time > nextSendPlayerLocTime) {
                this.sendPacket(new PacketWorldPlayerLocationNotify(this.getWorld()));
                this.sendPacket(new PacketScenePlayerLocationNotify(this.getScene()));
                this.resetSendPlayerLocTime();
            }
        }

        this.doDailyReset();

        var timeNow = Utils.getCurrentSeconds();
        if (activityManager != null) activityManager.onTick(System.currentTimeMillis());
        // Start, recall and claim all use Inventory; refresh and its packet need the same snapshot.
        synchronized (getInventory()) {
            var needNotify = emu.grasscutter.game.expedition.ExpeditionClaims.refresh(this,timeNow);
            if (needNotify) {
                this.save();
                this.sendPacket(new PacketAvatarExpeditionDataNotify(this.getExpeditionInfo()));
            }
        }

        this.getForgingManager().sendPlayerForgingUpdate();

        this.getResinManager().rechargeResin();

        this.getSatiationManager().reduceSatiation();

        // A player who has not been through onLogin has no home yet, and this used to throw on
        // every tick, taking the quest tick below down with it
        if (this.getHome() != null) {
            this.getHome().updateHourlyResources(this);
        }

        this.getQuestManager().onTick();
    }

    private void doDailyReset() {
        doDailyReset(Instant.now());
    }

    protected void doDailyReset(Instant now) {
        synchronized (dailyResetLock) {
            resetDailyState(now);
        }
    }

    private void resetDailyState(Instant now) {
        var battlePass = getBattlePassManager();
        if (battlePass != null && battlePass.refreshMissions(now)) {
            battlePass.triggerMission(WatcherTriggerType.TRIGGER_LOGIN);
        }
        int currentTime = Math.toIntExact(now.getEpochSecond());

        var currentDate = GameCalendar.resetDay(now);
        var lastResetDate = GameCalendar.resetDay(Instant.ofEpochSecond(getLastDailyReset()));

        // Birthday mail uses midnight; Welkin uses 04:00. Neither needs a new quota reset to
        // retry a previously refused reward, and both retain their own persisted claim guard.
        BirthdayMailSystem.checkAndSend(this, GameCalendar.calendarDay(now));
        // Initial login retains its existing reward order, after the full inventory is sent.
        if (isOnline()) getTodayMoonCard(currentDate);

        if (!currentDate.isAfter(lastResetDate)) {
            return;
        }

        // The weekly-boss claim counter refreshes with the weekly reset. doDailyReset only runs
        // once per game day, so comparing the Monday that starts each week - rather than
        // "today is Monday" - still resets for a player who skips Monday and logs in on Tuesday.
        long lastWeekStart = GameCalendar.weekStart(lastResetDate).toEpochDay();
        long currentWeekStart = GameCalendar.weekStart(currentDate).toEpochDay();
        synchronized (getInventory()) {
            this.setForgePoints(300_000);
            if (currentWeekStart > lastWeekStart) {
                this.setWeeklyBossChestNum(0);
            }
            this.setResinBuyCount(0);
        }

        if (this.dailyTaskManager != null) {
            // Asked, not forced: the commissions keep their own record of which day they belong to,
            // and only draw a new set when the one they are holding is genuinely from an older one.
            this.dailyTaskManager.resetDailyTasksForNewDay(now);
        }

        this.setLastDailyReset(currentTime);
        save();
        if (isOnline() && activityManager != null) activityManager.onDailyReset(now.toEpochMilli());
    }

    public void resetSendPlayerLocTime() {
        this.nextSendPlayerLocTime = System.currentTimeMillis() + 5000;
    }

    @PostLoad
    private void onLoad() {
        this.saveGuard = new PlayerSaveGuard(this, this.saveStamp, true);
        this.expeditionInfo = this.expeditionInfo == null
                ? new java.util.concurrent.ConcurrentHashMap<>()
                : new java.util.concurrent.ConcurrentHashMap<>(this.expeditionInfo);
        if (this.codex == null) this.codex = new PlayerCodex(this);
        if (unlockedCombines == null) unlockedCombines = new HashSet<>();
        if (unlockedRecipies == null) unlockedRecipies = new HashMap<>();
        if (unlockedForgingBlueprints == null) unlockedForgingBlueprints = new HashSet<>();
        if (activeForges == null) activeForges = new ArrayList<>();
        if (activeCookCompounds == null) activeCookCompounds = new HashMap<>();
        this.getCodex().setPlayer(this);
        this.getProgressManager().setPlayer(this);
        // The persistence callback runs before loadFromDatabase can repair a legacy save.
        if (this.teamManager == null) this.teamManager = new TeamManager(this);
        else this.teamManager.setPlayer(this);
    }

    public void save() {
        DatabaseHelper.savePlayer(this);
    }

    public void loadFromDatabase() {

        if (this.getTeamManager() == null) {
            this.teamManager = new TeamManager(this);
        }
        if (this.getCodex() == null) {
            this.codex = new PlayerCodex(this);
        }
        if (this.getProfile().getUid() == 0) {
            this.getProfile().syncWithCharacter(this);
        }

        var runner = Grasscutter.getThreadPool();
        runner.submit(() -> this.achievements = Achievements.getByPlayer(this));

        runner.submit(
                () -> {
                    // The game socket accepts connections while resources are still loading.
                    // Wait for resource tables before binding any saved quest definitions.
                    if (!emu.grasscutter.data.ResourceLoader.isLoadedAll()) {
                        Grasscutter.getLogger()
                                .warn(
                                        "Player {} connected while resources are still loading."
                                                + " Waiting before reading saved data.",
                                        this.getUid());
                        for (int spin = 0;
                                spin < 1800 && !emu.grasscutter.data.ResourceLoader.isLoadedAll();
                                spin++) {
                            try {
                                Thread.sleep(100);
                            } catch (InterruptedException interrupted) {
                                Thread.currentThread().interrupt();
                                break;
                            }
                        }
                    }
                    this.getAvatars().loadFromDatabase();
                    this.getQuestManager().loadFromDatabase();
                    // Recover earned characters before inventory resolves saved equipment owners.
                    this.getAvatars().recoverLegacyTrialAvatars();
                    this.getInventory().loadFromDatabase();
                });

        runner.submit(this.getFriendsList()::loadFromDatabase);
        runner.submit(this.getMailHandler()::loadFromDatabase);

        runner.submit(this::loadBattlePassManager);
        runner.submit(
                () -> {
                    this.loadDailyTaskManager();
                    this.dailyTaskManager.onPlayerLogin();
                });

        Utils.waitFor(() -> this.getAvatars().isLoaded() && this.getInventory().isLoaded());

        this.getPlayerProgress().setPlayer(this);
    }

    public synchronized void rememberDungeonReturnLocation(DungeonReturnLocation origin) {
        if (origin == null) return;
        this.dungeonReturnLocation = origin;
        this.save();
    }

    private void recoverDungeonLoginLocation() {
        var savedScene = GameData.getSceneDataMap().get(this.getSceneId());
        if (savedScene == null || savedScene.getSceneType() != SceneType.SCENE_DUNGEON) return;
        var origin = DungeonReturnLocation.resolve(this.dungeonReturnLocation);
        this.setSceneId(origin.getSceneId());
        this.position.set(origin.getPosition());
    }

    public void onLogin() {
        // Quest and scene admission conditions need loaded activities. Publish their packets
        // after the player/avatar snapshot, at the existing activity-login stage below.
        this.activityManager = new ActivityManager(this, true);
        this.getCodex().onLogin();
        this.getSotsManager().startRecovery();
        this.getTeamManager().repairPersistentTeams();

        // Union the defaults in on every login, not just when the player has none. A save made
        // against an older resource set keeps its old tag set for good otherwise, and a scene tag
        // is what picks which variant of a map the client loads - an account missing the newer
        // default tags loads the pre-prologue Mondstadt and replays the opening Paimon talk.
        this.applyStartingSceneTags();

        if (GameHome.HOME_SCENE_IDS.contains(this.getSceneId())) {
            this.setSceneId(this.prevScene <= 0 ? 3 : this.prevScene);
            var pos = this.getPrevPosForHome();
            if (pos.equals(Position.ZERO)) {
                pos = ScriptLoader.getSceneMeta(this.getSceneId()).config.born_pos;
            }
            this.position.set(pos);
        }

        this.recoverDungeonLoginLocation();

        World world = new World(this);
        if (!world.tryAddPlayer(this)) {
            throw new IllegalStateException(
                    "Cannot enter login scene " + this.getSceneId() + " for uid " + this.getUid());
        }

        // A player can log out and back in *inside* a scene that replaces the party and grants
        // scene-level avatar abilities - Stormterror's Lair (scene 20020) forces the Traveler and
        // grants Dvalin_S01_AirGun, the bow needed to shoot the dragon. Only the scene-transfer
        // path (World.transferPlayerToScene) ran TeamManager.applyAbilities, so logging in inside
        // such a scene kept the ordinary party and never received the domain ability.
        // A quit in the middle of a domain fight can snapshot a position that is off the arena
        // floor - the player was mid-air over the void when the save was taken. Nothing else
        // corrects it on the next login: Scene.checkPlayerRespawn only pulls players back above
        // die_y, and a position saved a few dozen metres above the void floor passes that test
        // easily (Stormterror's Lair saves Y ~= -450 against born_pos.y 50 and die_y -500). The
        // player then spends the whole session beneath the map while the dragon, 450m overhead,
        // stays outside the client's render range - the "state was not loaded correctly" symptom
        // of quitting mid-quest. Dungeons are bounded and small, so a saved position far below
        // the entry point there is always the void snapshot; the overworld is not, and is left
        // alone.
        var loginScene = this.getScene();
        if (loginScene != null) {
            var sceneConfig = loginScene.getScriptManager().getConfig();
            if (sceneConfig != null
                    && loginScene.getSceneType() == SceneType.SCENE_DUNGEON
                    && sceneConfig.born_pos != null
                    && this.position.getY() < sceneConfig.born_pos.getY() - LOGIN_FLOOR_MARGIN) {
                Grasscutter.getLogger()
                        .warn(
                                "Player {} logged in at Y {} in dungeon scene {}, {}m below the"
                                        + " entry point - moving back to the scene's born_pos",
                                this.getUid(),
                                this.position.getY(),
                                this.getSceneId(),
                                sceneConfig.born_pos.getY() - this.position.getY());
                this.position.set(sceneConfig.born_pos);
                if (sceneConfig.born_rot != null) this.rotation.set(sceneConfig.born_rot);
            }

            this.getTeamManager().applyAbilities(loginScene);
        }

        this.setProperty(
                PlayerProperty.PROP_PLAYER_MP_SETTING_TYPE, this.getMpSetting().getNumber(), false);
        this.setProperty(PlayerProperty.PROP_IS_MP_MODE_AVAILABLE, 1, false);

        this.doDailyReset();

        getQuestManager().onLogin();

        session.send(new PacketPlayerDataNotify(this));
        session.send(new PacketStoreWeightLimitNotify());
        session.send(new PacketPlayerStoreNotify(this));
        session.send(new PacketItemCdGroupTimeNotify(this));
        this.getTeamManager().refreshTeamSkillLevelBonuses(false);
        session.send(new PacketAvatarDataNotify(this));
        session.send(new PacketAvatarSelectionDataNotify());
        session.send(new PacketAvatarWeaponSkinDataNotify(this));

        this.getServer().getShopSystem().sendProductPriceCatalog(session);

        this.getProgressManager().onPlayerLogin();
        InvestigationHandbook.onPlayerLogin(this);
        // Seed the domain catalogue before the handbook opens; subsequent 20841 requests
        // refresh the same player-specific data after rank/rotation changes.
        session.send(new PacketGetDailyDungeonEntryInfoRsp(this, 3));

        session.send(new PacketFinishedParentQuestNotify(this));
        // The client replays the opening cutscene for as long as it believes the prologue is
        // unplayed, and it decides that for itself - no server cutscene setting reaches it. Saying
        // every main quest is finished is the only lever there is.
        if (emu.grasscutter.config.Configuration.GAME_OPTIONS.forceFinishMainQuestsOnLogin) {
            emu.grasscutter.game.quest.ForcedQuests.apply(
                    this, emu.grasscutter.game.quest.ForcedQuests.allMainQuests());
        }
        // Replayed every login: these have no server-side quest data, so nothing else would tell
        // the client about them and the region would lock itself again.
        if (this.forcedFinishedQuests != null && !this.forcedFinishedQuests.isEmpty()) {
            emu.grasscutter.game.quest.ForcedQuests.notify(this, this.forcedFinishedQuests);
        }
        session.send(new PacketBattlePassAllDataNotify(this));
        session.send(new PacketWorldWatcherAllDataNotify(this));
        session.send(new PacketBeyondCosmeticDataNotify(this));
        session.send(new PacketQuestListNotify(this));
        session.send(new PacketQuestGlobalVarNotify(this));
        session.send(new PacketCodexDataFullNotify(this));
        session.send(new PacketAllWidgetDataNotify(this));
        getArtifactTransmuter().onLogin();
        getMusicGameBook().onLogin();

        this.achievements.onLogin(this);

        session.send(new PacketWidgetGadgetAllDataNotify());
        session.send(new PacketCombineDataNotify(this.unlockedCombines));
        session.send(new PacketGetChatEmojiCollectionRsp(this.getChatEmojiIdList()));
        this.forgingManager.sendForgeDataNotify();
        this.resinManager.onPlayerLogin();
        this.cookingManager.sendCookDataNotify();
        EscoffierCooking.sync(this);
        this.cookingCompoundManager.onPlayerLogin();
        this.teamManager.onPlayerLogin();

        getTodayMoonCard();

        this.getBattlePassManager().triggerMission(WatcherTriggerType.TRIGGER_LOGIN);

        this.furnitureManager.onLogin();

        var homeWorld = this.getServer().getHomeWorldOrCreate(this);
        homeWorld.setHost(this);
        this.home = homeWorld.getHome();
        this.setCurHomeWorld(homeWorld);
        home.onOwnerLogin(this);

        this.activityManager.onPlayerLogin();

        session.send(new PacketPlayerEnterSceneNotify(this));
        session.send(new PacketPlayerLevelRewardUpdateNotify(rewardedLevels));

        this.hasSentLoginPackets = true;

        session.setState(SessionState.ACTIVE);

        PlayerJoinEvent event = new PlayerJoinEvent(this);
        event.call();
        if (event.isCanceled()) {
            session.close();
            return;
        }

        getServer().registerPlayer(this);
        this.getTeamManager().restoreQuestTrialAvatars();
    }

    public void onLogout() {
        try {
            runLogoutStep("statue recovery", () -> this.getSotsManager().stopRecovery());
            runLogoutStep("matchmaking", () -> this.getServer().getCrucibleMatchSystem().cancel(this));
            runLogoutStep("chat history", () -> this.getServer().getChatSystem().clearHistoryOnLogout(this));
            runLogoutStep("stamina", () -> this.getStaminaManager().stopSustainedStaminaHandler());
            runLogoutStep("dungeon exit", () -> this.getServer().getDungeonSystem().exitDungeon(this));
            runLogoutStep("world departure", () -> {
                var world = this.getWorld();
                if (world != null) world.removePlayer(this);
            });
            runLogoutStep("profile", () -> this.getProfile().syncWithCharacter(this));
            runLogoutStep("co-op requests", () -> this.getCoopRequests().clear());
            runLogoutStep("home requests", () -> {
                for (var request : new ArrayList<>(this.getEnterHomeRequests().values()))
                    runLogoutStep("home request reply", () -> this.expireEnterHomeRequest(request, true));
                this.getEnterHomeRequests().clear();
            });

            runLogoutStep("player save", this::save);
            runLogoutStep("avatar saves", () -> {
                // Scene departure may replace a temporary party. Save the loaded owned avatars,
                // including inactive members, and keep each save independent of the others.
                for (var avatar : new ArrayList<>(this.getAvatars().getAvatars().values()))
                    runLogoutStep("avatar save " + (avatar == null ? "missing" : avatar.getAvatarId()),
                            () -> avatar.save());
            });
            runLogoutStep("friend profiles", () -> this.getFriendsList().save());
            runLogoutStep("quit event", () -> new PlayerQuitEvent(this).call());
        } finally {
            removeFromServer();
        }
    }

    private void runLogoutStep(String step, Runnable action) {
        try {
            action.run();
        } catch (Throwable failure) {
            Grasscutter.getLogger().warn("Player (UID {}) logout step '{}' failed", getUid(), step, failure);
        }
    }

    public void removeFromServer() {

        getServer().getPlayers().values().removeIf(player1 -> player1 == this);
    }

    public void unfreezeUnlockedScenePoints(int sceneId) {

        GameData.getScenePointEntryMap().values().stream()
                .filter(
                        scenePointEntry ->
                                "DungeonEntry".equals(scenePointEntry.getPointData().getType())
                                        && scenePointEntry.getPointData().isGroupLimit())
                .forEach(
                        scenePointEntry -> {
                            val pointId = scenePointEntry.getPointData().getId();
                            if (unlockedScenePoints.get(sceneId).contains(pointId)) {
                                this.sendPacket(
                                        new PacketUnfreezeGroupLimitNotify(pointId, sceneId));
                            }
                        });
    }

    public void unfreezeUnlockedScenePoints() {
        unlockedScenePoints.keySet().forEach(sceneId -> unfreezeUnlockedScenePoints(sceneId));
    }

    public int getLegendaryKey() {
        return this.getProperty(PlayerProperty.PROP_PLAYER_LEGENDARY_KEY);
    }

    public synchronized void addLegendaryKey(int count) {
        this.setProperty(PlayerProperty.PROP_PLAYER_LEGENDARY_KEY, getLegendaryKey() + count);
    }

    public synchronized void useLegendaryKey(int count) {
        this.setProperty(PlayerProperty.PROP_PLAYER_LEGENDARY_KEY, getLegendaryKey() - count);
    }

    public int getPropertyMin(PlayerProperty prop) {
        if (prop.isDynamicRange()) {
            return 0;
        } else {
            return prop.getMin();
        }
    }

    public int getPropertyMax(PlayerProperty prop) {
        if (prop.isDynamicRange()) {
            return switch (prop) {
                case PROP_CUR_SPRING_VOLUME -> getProperty(PlayerProperty.PROP_MAX_SPRING_VOLUME);
                case PROP_CUR_PERSIST_STAMINA -> getProperty(PlayerProperty.PROP_MAX_STAMINA);
                default -> 0;
            };
        } else {
            return prop.getMax();
        }
    }

    private boolean setPropertyWithSanityCheck(PlayerProperty prop, int value, boolean sendPacket) {
        var currentValue = this.properties.getOrDefault(prop.getId(), 0);

        var event = new PlayerPropertyChangeEvent(this, prop, currentValue, value);
        if (!event.call()) return false;

        prop = event.getProperty();
        value = event.getNewValue();

        var min = this.getPropertyMin(prop);
        var max = this.getPropertyMax(prop);
        if (min <= value && value <= max) {
            this.properties.put(prop.getId(), value);
            if (sendPacket) {

                switch (prop) {
                    case PROP_PLAYER_EXP -> this.sendPacket(
                            new PacketPlayerPropChangeReasonNotify(
                                    this,
                                    prop,
                                    currentValue,
                                    value,
                                    PropChangeReason.PropChangeReason_PROP_CHANGE_PLAYER_ADD_EXP));
                    case PROP_PLAYER_LEVEL -> this.sendPacket(
                            new PacketPlayerPropChangeReasonNotify(
                                    this,
                                    prop,
                                    currentValue,
                                    value,
                                    PropChangeReason.PropChangeReason_PROP_CHANGE_LEVELUP));
                    case PROP_MAX_STAMINA -> this.sendPacket(
                            new PacketPlayerPropChangeReasonNotify(
                                    this,
                                    prop,
                                    currentValue,
                                    value,
                                    PropChangeReason.PropChangeReason_PROP_CHANGE_CITY_LEVELUP));
                }

                this.sendPacket(new PacketPlayerPropNotify(this, prop));
                this.sendPacket(new PacketPlayerPropChangeNotify(this, prop, value - currentValue));
            }
            return true;
        } else {
            return false;
        }
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof Player otherPlayer && this.id == otherPlayer.getUid();
    }

    @Override
    public String toString() {
        return "Player UID: %s; Nickname: %s; Account: %s"
                .formatted(this.id, this.nickname, this.account);
    }

    public enum SceneLoadState {
        NONE(0),
        LOADING(1),
        INIT(2),
        LOADED(3);

        @Getter private final int value;

        SceneLoadState(int value) {
            this.value = value;
        }
    }
}
