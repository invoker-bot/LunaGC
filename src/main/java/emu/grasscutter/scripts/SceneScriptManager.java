package emu.grasscutter.scripts;

import static emu.grasscutter.GameConstants.ENTITY_ID_BIT_SHIFT;
import static emu.grasscutter.scripts.constants.EventType.EVENT_TIMER_EVENT;

import com.github.davidmoten.rtreemulti.RTree;
import com.github.davidmoten.rtreemulti.geometry.Geometry;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.server.Grid;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.entity.*;
import emu.grasscutter.game.entity.gadget.platform.BaseRoute;
import emu.grasscutter.game.props.EntityIdType;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.net.proto.VisionTypeOuterClass;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.scripts.service.*;
import emu.grasscutter.server.event.game.SceneMetaLoadEvent;
import emu.grasscutter.server.packet.send.PacketGroupSuiteNotify;
import emu.grasscutter.utils.*;
import io.netty.util.concurrent.FastThreadLocalThread;
import java.io.*;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import javax.annotation.*;
import kotlin.Pair;
import lombok.val;
import org.luaj.vm2.*;
import org.luaj.vm2.lib.jse.CoerceJavaToLua;

public class SceneScriptManager {
    private final Scene scene;
    private final Map<String, Integer> variables;
    private SceneMeta meta;
    private volatile boolean isInit;
    private volatile boolean initAttempted;
    private final CompletableFuture<Boolean> initialization = new CompletableFuture<>();
    private boolean noCacheGroupGridsToDisk;

    private record TimeAxisKey(int groupId, String identifier) {}
    private final Map<TimeAxisKey, SceneTimeAxis> timeAxis = new ConcurrentHashMap<>();
    private volatile boolean destroyed;

    /** current triggers controlled by RefreshGroup */
    private final Map<Integer, Set<SceneTrigger>> currentTriggers;

    private final Set<SceneTrigger> ongoingTriggers;
    private final Map<String, Set<SceneTrigger>> triggersByGroupScene;
    private record GroupTimerKey(int groupId, String source) {}
    private static final class GroupTimer {
        final SceneGroup group;
        final String source;
        final java.util.function.BooleanSupplier roundCurrent;
        int taskId;
        Future<?> callback;
        boolean valid = true, fired, executing;

        GroupTimer(SceneGroup group, String source, java.util.function.BooleanSupplier roundCurrent) {
            this.group = group;
            this.source = source;
            this.roundCurrent = roundCurrent;
        }
    }
    private final Map<GroupTimerKey, GroupTimer> activeGroupTimers;
    private record TriggerKey(int groupId, String name) {
        TriggerKey(SceneTrigger trigger) { this(trigger.currentGroup.id, trigger.getName()); }
    }
    private final Map<TriggerKey, AtomicInteger> triggerInvocations;
    private record RegionKey(int groupId, int configId) {}
    private final Map<RegionKey, EntityRegion> regionsByConfig = new HashMap<>();
    private final Map<Integer, EntityRegion> regions; // <EntityId-Region>
    private final Map<Integer, SceneGroup> sceneGroups;
    private final Map<Integer, SceneGroup> localGroups = new ConcurrentHashMap<>();
    private final Map<Integer, SceneGroupInstance> sceneGroupsInstances;
    private final Map<Integer, SceneGroupInstance> cachedSceneGroupsInstances;
    private final boolean persistentGroups;
    private ScriptMonsterTideService scriptMonsterTideService;
    private record MonsterTideKey(int groupId, String source) {}
    private final Map<MonsterTideKey, ScriptMonsterTideService> monsterTides = new LinkedHashMap<>();
    private ScriptMonsterSpawnService scriptMonsterSpawnService;
    private final ScriptMonsterSpawnQueue monsterSpawnQueue;
    /** blockid - loaded groupSet */
    private final Map<Integer, Set<SceneGroup>> loadedGroupSetPerBlock;

    private static final ConcurrentMap<Integer, CompletableFuture<List<Grid>>> sharedGroupGrids =
            new ConcurrentHashMap<>();
    private final ConcurrentMap<Integer, CompletableFuture<List<Grid>>> localGroupGrids =
            new ConcurrentHashMap<>();
    public static final ExecutorService eventExecutor;

    static {
        eventExecutor =
                new ThreadPoolExecutor(
                        4,
                        4,
                        60,
                        TimeUnit.SECONDS,
                        new LinkedBlockingDeque<>(10000),
                        FastThreadLocalThread::new,
                        new ThreadPoolExecutor.AbortPolicy());
    }

    public SceneScriptManager(Scene scene) {
        this(scene, true);
    }

    public SceneScriptManager(Scene scene, boolean persistentGroups) {
        this.scene = scene;
        this.persistentGroups = persistentGroups;
        this.monsterSpawnQueue = new ScriptMonsterSpawnQueue(scene, scene.getScheduler());
        this.currentTriggers = new ConcurrentHashMap<>();
        this.ongoingTriggers = ConcurrentHashMap.newKeySet();
        this.triggersByGroupScene = new ConcurrentHashMap<>();
        this.activeGroupTimers = new ConcurrentHashMap<>();
        this.triggerInvocations = new ConcurrentHashMap<>();

        this.regions = new ConcurrentHashMap<>();
        this.variables = new ConcurrentHashMap<>();
        this.sceneGroups = new ConcurrentHashMap<>();
        this.sceneGroupsInstances = new ConcurrentHashMap<>();
        this.cachedSceneGroupsInstances = new ConcurrentHashMap<>();
        this.scriptMonsterSpawnService = new ScriptMonsterSpawnService(this);
        this.loadedGroupSetPerBlock = new ConcurrentHashMap<>();

        // TEMPORARY
        if (this.getScene().getId() < 10
                && !Grasscutter.getConfig().server.game.enableScriptInBigWorld) {
            this.initAttempted = true;
            this.initialization.complete(false);
            return;
        }

        // Create
        new Thread(this::init).start();
    }

    public Scene getScene() {
        return scene;
    }

    public SceneConfig getConfig() {
        for (int i = 0; i < 10; ++i) {
            if (this.isInit) {
                return this.meta.config;
            }
            if (this.initAttempted) {
                return null;
            }
            Utils.sleep(100);
        }
        return null;
    }

    public Map<Integer, SceneBlock> getBlocks() {
        // init() leaves meta null when the scene has no script meta on disk, and getConfig()
        // already reports that case gracefully. Iterating blocks must not be the thing that throws.
        return this.meta == null ? Collections.emptyMap() : this.meta.blocks;
    }

    @Nullable public Map<String, Integer> getVariables(int group_id) {
        if (this.getCachedGroupInstanceById(group_id) == null) return Collections.emptyMap();
        return getCachedGroupInstanceById(group_id).getCachedVariables();
    }

    public Set<SceneTrigger> getTriggersByEvent(int eventId) {
        return currentTriggers.computeIfAbsent(eventId, e -> ConcurrentHashMap.newKeySet());
    }

    public int getTriggerCount() {
        return currentTriggers.size();
    }

    public void registerTrigger(List<SceneTrigger> triggers) {
        triggers.forEach(this::registerTrigger);
    }

    public void registerTrigger(SceneTrigger trigger) {
        this.triggerInvocations.put(new TriggerKey(trigger), new AtomicInteger(0));
        this.getTriggersByEvent(trigger.getEvent()).add(trigger);
        Grasscutter.getLogger()
                .trace(
                        "Registered trigger {} from group {}", trigger.getName(), trigger.getCurrentGroup().id);
    }

    public void deregisterTrigger(List<SceneTrigger> triggers) {
        triggers.forEach(this::deregisterTrigger);
    }

    public void deregisterTrigger(SceneTrigger trigger) {
        this.getTriggersByEvent(trigger.getEvent()).remove(trigger);
        Grasscutter.getLogger()
                .trace(
                        "deregistered trigger {} from group {}",
                        trigger.getName(),
                        trigger.getCurrentGroup().id);
    }

    public void resetTriggers(int eventId) {
        currentTriggers.put(eventId, ConcurrentHashMap.newKeySet());
    }

    public void resetTriggersForGroupSuite(SceneGroup group, int suiteIndex) {
        Grasscutter.getLogger().debug("reset triggers for group {} suite {}", group.id, suiteIndex);
        var suite = group.getSuiteByIndex(suiteIndex);
        if (suite == null) {
            Grasscutter.getLogger()
                    .warn(
                            "Trying to load null suite Triggers for group {} with suiteindex {}",
                            group.id,
                            suiteIndex);
            return;
        }

        var groupSceneTriggers = triggersByGroupScene.get(group.id + "_" + suiteIndex);
        if (groupSceneTriggers == null) {
            groupSceneTriggers = new HashSet<>();
        }

        if (!groupSceneTriggers.isEmpty()) {
            for (var trigger : groupSceneTriggers) {
                currentTriggers.get(trigger.getEvent()).remove(trigger);
            }
            groupSceneTriggers.clear();
        }

        if (!suite.sceneTriggers.isEmpty()) {
            groupSceneTriggers.addAll(suite.sceneTriggers);
            for (var trigger : groupSceneTriggers) {
                registerTrigger(trigger);
                /*this.currentTriggers.computeIfAbsent(trigger.event, k -> ConcurrentHashMap.newKeySet())
                .add(trigger);*/
            }
        }
        triggersByGroupScene.put(group.id + "_" + suiteIndex, groupSceneTriggers);
    }

    public void refreshGroup(SceneGroupInstance groupInstance) {
        if (groupInstance == null || groupInstance.getLuaGroup().suites == null) {
            return;
        }
        // for (int i = 1; i<= group.suites.size();i++){
        // refreshGroup(group, i);
        refreshGroup(
                groupInstance, groupInstance.getActiveSuiteId(), false); // Refresh the last group triggers
        // }
    }

    public int refreshGroup(
            SceneGroupInstance groupInstance, int suiteIndex, boolean excludePrevSuite) {
        return this.refreshGroup(groupInstance, suiteIndex, excludePrevSuite, null);
    }

    public int refreshGroup(
            SceneGroupInstance groupInstance,
            int suiteIndex,
            boolean excludePrevSuite,
            List<GameEntity> entitiesAdded) {
        SceneGroup group = groupInstance.getLuaGroup();
        if (suiteIndex == 0) {
            if (excludePrevSuite) {
                suiteIndex = group.findInitSuiteIndex(groupInstance.getActiveSuiteId());
            } else suiteIndex = group.findInitSuiteIndex(0);
        }
        if (suiteIndex == 0) return 0;

        var suiteData = group.getSuiteByIndex(suiteIndex);
        if (suiteData == null) {
            Grasscutter.getLogger().warn("Group {} suite {} not found", group.id, suiteIndex);
            group.setLoaded(false);
            group.load(this.scene.getId());
            suiteData = group.getSuiteByIndex(suiteIndex);
            if (suiteData == null) {
                return 0;
            }
            Grasscutter.getLogger()
                    .error("Group {} suite {} nvm, I found it. This is BAD", group.id, suiteIndex);
        }

        int prevSuiteIndex = groupInstance.getActiveSuiteId();
        boolean waitForOne = false;
        SceneSuite prevSuiteData = null;
        if (prevSuiteIndex != 0) {
            prevSuiteData = group.getSuiteByIndex(prevSuiteIndex);
            if (prevSuiteData != null) {
                if (prevSuiteData.ban_refresh && !suiteData.ban_refresh) {
                    waitForOne = true;
                }
            }
        }

        if (waitForOne
                && (groupInstance.getTargetSuiteId() == 0
                        || suiteIndex != groupInstance.getTargetSuiteId())) {
            groupInstance.setTargetSuiteId(suiteIndex);
            Grasscutter.getLogger()
                    .debug("Group {} suite {} wating one more refresh", group.id, suiteIndex);
            return 0;
        }

        groupInstance.setTargetSuiteId(0);
        cancelGroupMonsterSpawns(group.id);
        cancelGroupTimerTasks(group.id);

        if (prevSuiteData != null) {
            removeGroupSuite(group, prevSuiteData);
        } // Remove old group suite

        this.addGroupSuite(groupInstance, suiteData, entitiesAdded);

        // refreshGroup may be called by a trigger.
        // If that trigger has been refreshed, ensure it does not get
        // deregistered anyway when the trigger completes its invocation.
        for (var triggerSet : currentTriggers.values()) {
            var toSave = new HashSet<SceneTrigger>(triggerSet);
            toSave.retainAll(ongoingTriggers);
            toSave.forEach(t -> t.setPreserved(true));
        }

        // Refesh variables here
        group.variables.forEach(
                variable -> {
                    if (!variable.no_refresh)
                        groupInstance.getCachedVariables().put(variable.name, variable.value);
                });

        groupInstance.setActiveSuiteId(suiteIndex);
        groupInstance.setLastTimeRefreshed(getScene().getWorld().getGameTime());

        // Call EVENT_GROUP_REFRESH for any action trigger waiting for it
        callEvent(new ScriptArgs(groupInstance.getGroupId(), EventType.EVENT_GROUP_REFRESH));

        return suiteIndex;
    }

    public boolean refreshGroupSuite(int groupId, int suiteId) {
        var targetGroupInstance = getGroupInstanceById(groupId);
        if (targetGroupInstance == null) {
            getGroupById(
                    groupId); // Load the group, this ensures an instance is created and the if
                              // neccesary
            // unloaded, but the suite data is stored
            targetGroupInstance = getGroupInstanceById(groupId);
            Grasscutter.getLogger()
                    .debug(
                            "Tried to refresh group suite {} in an unloaded and uncached group {}"
                                + " in scene {}.",
                            suiteId,
                            groupId,
                            getScene().getId());
            if (targetGroupInstance == null) return false;
        }
        Grasscutter.getLogger().debug("Refreshing group {} suite {}", groupId, suiteId);
        suiteId =
                refreshGroup(
                        targetGroupInstance,
                        suiteId,
                        false); // If suiteId is zero, the value of suiteId changes
        if (suiteId <= 0) return false; // A missing or deferred suite has not been applied.
        scene.broadcastPacket(new PacketGroupSuiteNotify(groupId, suiteId));

        return true;
    }

    /** Store the latest applied override per scene/group; suite zero removes that override. */
    private static boolean rememberQuestGroupSuite(
            List<QuestGroupSuite> saved, int sceneId, int groupId, int suiteId) {
        if (saved == null || sceneId <= 0 || groupId <= 0 || suiteId < 0) return false;
        synchronized (saved) {
            int matches = 0;
            int previous = -1;
            for (var entry : saved) {
                if (entry != null && entry.getScene() == sceneId && entry.getGroup() == groupId) {
                    matches++;
                    previous = entry.getSuite();
                }
            }
            if ((suiteId == 0 && matches == 0)
                    || (suiteId > 0 && matches == 1 && previous == suiteId)) return false;
            saved.removeIf(
                    entry ->
                            entry != null
                                    && entry.getScene() == sceneId
                                    && entry.getGroup() == groupId);
            if (suiteId > 0)
                saved.add(
                        QuestGroupSuite.of().scene(sceneId).group(groupId).suite(suiteId).build());
            return true;
        }
    }

    public boolean refreshGroupSuite(int groupId, int suiteId, GameQuest quest) {
        var result = refreshGroupSuite(groupId, suiteId);
        if (result
                && quest != null
                && rememberQuestGroupSuite(
                        quest.getMainQuest().getQuestGroupSuites(),
                        getScene().getId(),
                        groupId,
                        suiteId)) {
            // Begin actions may run after the initial quest save; persist the applied transition.
            quest.save();
        }
        return result;
    }

    public boolean refreshGroupMonster(int groupId) {
        var groupInstance = getGroupInstanceById(groupId);
        if (groupInstance == null) {
            Grasscutter.getLogger()
                    .warn(
                            "trying to refesh monster group in unloaded and uncached group {} in scene {}",
                            groupId,
                            getScene().getId());
            return false;
        }

        var group = groupInstance.getLuaGroup();
        var monstersToSpawn =
                group.monsters.values().stream()
                        .filter(
                                m -> {
                                    var entity = scene.getEntityByConfigId(m.config_id, groupId);
                                    return (entity == null
                                            || entity.getGroupId()
                                                    != group
                                                            .id); /*&& !groupInstance.getDeadEntities().contains(entity); */ // TODO: Investigate the usage of deadEntities
                                })
                        .map(mob -> createMonster(group.id, group.block_id, mob))
                        .toList(); // TODO check if it interferes with bigworld or anything else
        this.addEntities(monstersToSpawn);

        return true;
    }

    public EntityRegion getRegionById(int id) {
        return regions.get(id);
    }

    public synchronized void registerRegion(EntityRegion region) {
        var key = new RegionKey(region.getGroupId(), region.getConfigId());
        if (regionsByConfig.putIfAbsent(key, region) != null) return;
        regions.put(region.getId(), region);
        Grasscutter.getLogger()
                .trace(
                        "Registered region {} from group {}",
                        region.getMetaRegion().config_id,
                        region.getGroupId());
    }

    public void registerRegionInGroupSuite(SceneGroup group, SceneSuite suite) {
        suite.sceneRegions.stream()
                .filter(SceneScriptManager::hasRegionPosition)
                .map(region -> new EntityRegion(this.getScene(), region))
                .forEach(this::registerRegion);
    }

    // A script can declare a region before assigning its position. Neither the spatial index
    // nor the live trigger may substitute (0,0,0) or discard the other regions in its group.
    private static boolean hasRegionPosition(SceneRegion region) {
        return region != null && region.pos != null;
    }

    public synchronized void deregisterRegion(SceneRegion region) {
        var key = new RegionKey(region.getGroupId(), region.config_id);
        var existing = regionsByConfig.remove(key);
        if (existing != null) regions.remove(existing.getId(), existing);
    }

    public Map<Integer, Set<SceneGroup>> getLoadedGroupSetPerBlock() {
        return loadedGroupSetPerBlock;
    }

    /** A lifecycle check must not load a group which has already been unloaded. */
    public SceneGroup getLoadedGroupById(int groupId) {
        return sceneGroups.get(groupId);
    }

    /** Group calls must not revive unloaded definitions or bypass historical activity gates. */
    public boolean allowsGroupCall(@Nullable SceneGroup group) {
        return !destroyed && (group == null || getLoadedGroupById(group.id) == group
                && allowsActivityEntity(group.id, group));
    }

    // TODO optimize
    public SceneGroup getGroupById(int groupId) {
        if (!scene.getCrucibleSceneController().allows(groupId)) return null;
        if (!scene.getAsterBigSceneController().allows(groupId)) return null;
        var group = findGroupById(groupId);
        if (group != null && !this.sceneGroupsInstances.containsKey(groupId)) {
            this.getScene().onLoadGroup(List.of(group));
            this.getScene().onRegisterGroups();
        }
        return group;
    }

    /**
     * Looks a group up in the block metadata WITHOUT loading it.
     *
     * <p>getGroupById loads any group it finds that is not already instanced. Calling it from
     * inside the load path therefore re-entered the load for the group being loaded, and every
     * monster and chest in it was created twice.
     */
    public SceneGroup findGroupById(int groupId) {
        var local = localGroups.get(groupId);
        if (local != null) return local;
        return findGroupInBlocks(groupId);
    }

    /** Resolve static metadata without instantiating an event or a dynamic group. */
    public SceneGroup findGroupInBlocks(int groupId) {
        var blocks = getBlocks();
        // Most world groups encode their block (133003901 -> 3003). Some do not.
        var preferred = blocks.get((groupId / 1000) % 10000);
        if (preferred != null) {
            var group = readBlockGroup(preferred, groupId);
            if (group != null) return group;
        }
        for (var block : blocks.values()) {
            if (block == preferred) continue;
            var group = readBlockGroup(block, groupId);
            if (group != null) return group;
        }
        return null;
    }

    private SceneGroup readBlockGroup(SceneBlock block, int groupId) {
        scene.loadBlock(block);
        if (!block.isLoaded() || block.groups == null) return null;
        return block.groups.get(groupId);
    }

    /** Per-world definitions are never inserted into cached SceneMeta or the static group grid. */
    public void registerLocalGroups(Collection<SceneGroup> groups) {
        groups.forEach(group -> localGroups.put(group.id, group));
    }

    public void unregisterLocalGroups(Collection<Integer> ids) { ids.forEach(localGroups::remove); }

    public SceneGroupInstance getGroupInstanceById(int groupId) {
        return sceneGroupsInstances.getOrDefault(groupId, null);
    }

    public Map<Integer, SceneGroupInstance> getCachedGroupInstances() {
        return cachedSceneGroupsInstances;
    }

    public SceneGroupInstance getCachedGroupInstanceById(int groupId) {
        var instance = cachedSceneGroupsInstances.getOrDefault(groupId, null);
        if (instance == null && persistentGroups) {
            instance = DatabaseHelper.loadGroupInstance(groupId, scene.getWorld().getHost());
            if (instance != null) {
                cachedSceneGroupsInstances.put(groupId, instance);
                this.cachedSceneGroupsInstances.get(groupId).setCached(false);
                this.cachedSceneGroupsInstances.get(groupId).setLuaGroup(findGroupById(groupId));
            }
        }

        return instance;
    }

    private static void addGridPositionToMap(
            Map<GridPosition, Set<Integer>> map, int group_id, int vision_level, Position position) {
        // Convert position to grid position
        GridPosition gridPos;
        int width = Grasscutter.getConfig().server.game.visionOptions[vision_level].gridWidth;
        gridPos =
                new GridPosition((int) (position.getX() / width), (int) (position.getZ() / width), width);

        map.computeIfAbsent(gridPos, key -> new HashSet<>()).add(group_id);
    }

    private static int getGadgetVisionLevel(int gadget_id) {
        var gadget = GameData.getGadgetDataMap().get(gadget_id);
        if (gadget == null || gadget.getVisionLevel() == null) return 0;

        var visionOptions = Grasscutter.getConfig().server.game.visionOptions;
        for (int i = 0; i < visionOptions.length; i++)
            if (visionOptions[i].name.compareTo(gadget.getVisionLevel()) == 0) {
                return i;
            }

        return 0;
    }

    private void init() {
        try {
            if (destroyed) return;
            var event = new SceneMetaLoadEvent(getScene());
            event.call();
            if (event.isOverride()) noCacheGroupGridsToDisk = true;
            var loaded = ScriptLoader.getSceneMeta(getScene().getId());
            // Destruction may happen while the resource loader is still blocked.
            synchronized (scene) {
                if (!destroyed && loaded != null) {
                    this.meta = loaded;
                    this.isInit = true;
                }
            }
        } catch (RuntimeException error) {
            Grasscutter.getLogger()
                    .error("Scene {} script initialization failed", scene.getId(), error);
        } finally {
            this.initAttempted = true;
            this.initialization.complete(isInit && !destroyed);
        }
    }

    private CompletableFuture<List<Grid>> requestGridLoad() {
        // An overridden scene can use different group definitions under the same scene ID.
        var cache = noCacheGroupGridsToDisk ? localGroupGrids : sharedGroupGrids;
        return cache.computeIfAbsent(scene.getId(), id ->
                CompletableFuture.supplyAsync(() -> loadGroupGrids(id)));
    }

    /** The game loop polls for completion. It must never wait for Lua scripts or disk IO. */
    public boolean prepareGroupGrids() {
        var task = requestGridLoad();
        if (!task.isDone()) return false;
        readGridResult(task);
        return true;
    }

    public List<Grid> getGroupGrids() {
        return readGridResult(requestGridLoad());
    }

    private List<Grid> readGridResult(CompletableFuture<List<Grid>> task) {
        try {
            return task.join();
        } catch (CompletionException | CancellationException failure) {
            var cache = noCacheGroupGridsToDisk ? localGroupGrids : sharedGroupGrids;
            cache.remove(scene.getId(), task);
            throw failure;
        }
    }

    private List<Grid> loadGroupGrids(int sceneId) {
        var path = FileUtils.getCachePath("scene" + sceneId + "_grid.json");
        if (!noCacheGroupGridsToDisk && !Grasscutter.config.server.game.cacheSceneEntitiesEveryRun
                && Files.isRegularFile(path)) {
            try {
                var layers = JsonUtils.loadToList(path, Grid.class);
                if (layers != null && layers.size() >= 4
                        && layers.stream().allMatch(layer -> layer != null && layer.grid != null)) {
                    return List.copyOf(layers);
                }
                Grasscutter.getLogger().warn("Scene {} has an incomplete grid cache, rebuilding", sceneId);
            } catch (IOException | com.google.gson.JsonParseException | NumberFormatException error) {
                Grasscutter.getLogger().warn("Scene {} cannot read its grid cache, rebuilding", sceneId, error);
            }
        }

        var layers = buildGroupGrids(sceneId);
        if (!noCacheGroupGridsToDisk) {
            try {
                Files.createDirectories(path.getParent());
                Files.writeString(path, JsonUtils.encode(layers));
                Grasscutter.getLogger().info("Scene {} saved grid file.", sceneId);
            } catch (IOException error) {
                Grasscutter.getLogger().warn("Scene {} unable to save grid file", sceneId, error);
            }
        }
        return layers;
    }

    private List<Grid> buildGroupGrids(int sceneId) {
        List<Map<GridPosition, Set<Integer>>> groupPositions = new ArrayList<>();
        for (int i = 0; i < 6; i++) groupPositions.add(new HashMap<>());

        var visionOptions = Grasscutter.config.server.game.visionOptions;
        meta.blocks
                .values()
                .forEach(
                        block -> {
                            if (block.load(sceneId, meta.context) == null) return;
                            block.groups.values().stream()
                                    .filter(g -> !g.dynamic_load)
                                    .forEach(
                                            group -> {
                                                group.load(sceneId);

                                                // Add all entities here
                                                Set<Integer> vision_levels = new HashSet<>();

                                                if (group.monsters != null) {
                                                    group
                                                            .monsters
                                                            .values()
                                                            .forEach(
                                                                    m -> {
                                                                        addGridPositionToMap(
                                                                                groupPositions.get(m.vision_level),
                                                                                group.id,
                                                                                m.vision_level,
                                                                                m.pos);
                                                                        vision_levels.add(m.vision_level);
                                                                    });
                                                } else {
                                                    Grasscutter.getLogger()
                                                            .error("group.monsters null for group {}", group.id);
                                                }
                                                if (group.gadgets != null) {
                                                    group
                                                            .gadgets
                                                            .values()
                                                            .forEach(
                                                                    g -> {
                                                                        int vision_level =
                                                                                Math.max(
                                                                                        getGadgetVisionLevel(g.gadget_id), g.vision_level);
                                                                        addGridPositionToMap(
                                                                                groupPositions.get(vision_level),
                                                                                group.id,
                                                                                vision_level,
                                                                                g.pos);
                                                                        vision_levels.add(vision_level);
                                                                    });
                                                } else {
                                                    Grasscutter.getLogger()
                                                            .error("group.gadgets null for group {}", group.id);
                                                }

                                                if (group.npcs != null) {
                                                    group
                                                            .npcs
                                                            .values()
                                                            .forEach(
                                                                    n ->
                                                                            addGridPositionToMap(
                                                                                    groupPositions.get(n.vision_level),
                                                                                    group.id,
                                                                                    n.vision_level,
                                                                                    n.pos));
                                                } else {
                                                    Grasscutter.getLogger().error("group.npcs null for group {}", group.id);
                                                }

                                                if (group.regions != null) {
                                                    group
                                                            .regions
                                                            .values()
                                                            .stream()
                                                            .filter(SceneScriptManager::hasRegionPosition)
                                                            .forEach(
                                                                    r ->
                                                                            addGridPositionToMap(
                                                                                    groupPositions.get(0), group.id, 0, r.pos));
                                                } else {
                                                    Grasscutter.getLogger()
                                                            .error("group.regions null for group {}", group.id);
                                                }

                                                if (group.garbages != null && group.garbages.gadgets != null)
                                                    group.garbages.gadgets.forEach(
                                                            g ->
                                                                    addGridPositionToMap(
                                                                            groupPositions.get(g.vision_level),
                                                                            group.id,
                                                                            g.vision_level,
                                                                            g.pos));

                                                int max_vision_level = -1;
                                                if (!vision_levels.isEmpty()) {
                                                    for (int vision_level : vision_levels) {
                                                        if (max_vision_level == -1
                                                                || visionOptions[max_vision_level].visionRange
                                                                        < visionOptions[vision_level].visionRange)
                                                            max_vision_level = vision_level;
                                                    }
                                                }
                                                if (max_vision_level == -1) max_vision_level = 0;

                                                addGridPositionToMap(
                                                        groupPositions.get(max_vision_level),
                                                        group.id,
                                                        max_vision_level,
                                                        group.pos);
                                            });
                        });

        var groupGrids = new ArrayList<Grid>();
        for (int i = 0; i < 6; i++) {
            groupGrids.add(new Grid());
            groupGrids.get(i).grid = groupPositions.get(i);
        }
        return List.copyOf(groupGrids);
    }

    public boolean isInit() {
        return isInit;
    }

    public boolean isDestroyed() {
        return destroyed;
    }

    /**
     * Whether init() has finished, regardless of whether it found a scene meta. init() runs on its
     * own thread, so isInit() alone cannot tell "this scene has no scripts" apart from "the scripts
     * have not loaded yet" - and those two want opposite spawn behaviour.
     */
    public boolean isInitAttempted() {
        return initAttempted;
    }

    /** Reports the initialization outcome once; unavailable scenes also release their waiters. */
    public void whenInitialized(java.util.function.Consumer<Boolean> callback) {
        initialization.thenAccept(ready -> callback.accept(ready && !destroyed));
    }

    public void loadBlockFromScript(SceneBlock block) {
        block.load(scene.getId(), meta.context);
    }

    public void loadGroupFromScript(SceneGroup group) {
        group.load(getScene().getId());

        this.sceneGroups.put(group.id, group);
        if (this.getCachedGroupInstanceById(group.id) != null) {
            this.sceneGroupsInstances.put(group.id, this.cachedSceneGroupsInstances.get(group.id));
            this.cachedSceneGroupsInstances.get(group.id).setCached(false);
            this.cachedSceneGroupsInstances.get(group.id).setLuaGroup(group);
        } else {
            var instance =
                    new SceneGroupInstance(
                            group, getScene().getWorld().getHost(), persistentGroups);
            this.sceneGroupsInstances.put(group.id, instance);
            this.cachedSceneGroupsInstances.put(group.id, instance);
            this.cachedSceneGroupsInstances.get(group.id).setCached(false);
            this.cachedSceneGroupsInstances.get(group.id).setLuaGroup(group);
            instance.save(); // Save the instance
        }

        if (group.variables != null) {
            group.variables.forEach(
                    variable -> {
                        val variables = this.getVariables(group.id);
                        if (variables != null && !variables.containsKey(variable.name))
                            variables.put(variable.name, variable.value);
                    });
        }
    }

    public void unregisterGroup(SceneGroup group) {
        stopMonsterTides(group);
        this.scene.getSealBattleManager().onGroupUnloaded(group);
        this.scene.getScenePlayBattleManager().onGroupUnloaded(group);
        cancelGroupMonsterSpawns(group.id);
        cancelGroupTimers(group.id);
        this.sceneGroups.remove(group.id);
        this.sceneGroupsInstances.values().removeIf(i -> i.getLuaGroup() == group);
        this.cachedSceneGroupsInstances.values().stream()
                .filter(i -> i.getLuaGroup() == group)
                .forEach(s -> s.setCached(true));
    }

    public void checkRegions() {
        RegionMembershipTick.check(this, this.regions);
    }

    public List<EntityGadget> getGadgetsInGroupSuite(
            SceneGroupInstance groupInstance, SceneSuite suite) {
        var group = groupInstance.getLuaGroup();
        return suite.sceneGadgets.stream()
                .filter(
                        m -> {
                            var entity = scene.getEntityByConfigId(m.config_id, group.id);
                            return (entity == null || entity.getGroupId() != group.id)
                                    && !groupInstance.isScriptGadgetDestroyed(m.config_id)
                                    && (!m.isOneoff
                                            || !m.persistent
                                            || !groupInstance
                                                    .getDeadEntities()
                                                    .contains(m.config_id));
                        })
                .map(
                        g ->
                                createGadget(
                                        group.id,
                                        group.block_id,
                                        g,
                                        groupInstance.getCachedGadgetState(g)))
                .filter(Objects::nonNull)
                .peek(g -> groupInstance.cacheGadgetState(g.getMetaGadget(), g.getState()))
                .toList();
    }

    public List<EntityMonster> getMonstersInGroupSuite(
            SceneGroupInstance groupInstance, SceneSuite suite) {
        var group = groupInstance.getLuaGroup();
        return suite.sceneMonsters.stream()
                .filter(
                        m -> {
                            var entity = scene.getEntityByConfigId(m.config_id, group.id);
                            return (entity == null
                                    || entity.getGroupId()
                                            != group
                                                    .id); /*&& !groupInstance.getDeadEntities().contains(entity); */ // TODO:
                            // Investigate the usage of deadEntities
                        }) // TODO: Add persistent monster cached data
                .map(mob -> createMonster(group.id, group.block_id, mob))
                .filter(Objects::nonNull)
                .toList();
    }

    public void addGroupSuite(SceneGroupInstance groupInstance, SceneSuite suite) {
        this.addGroupSuite(groupInstance, suite, null);
    }

    public void addGroupSuite(
            SceneGroupInstance groupInstance, SceneSuite suite, List<GameEntity> entities) {
        // we added trigger first
        registerTrigger(suite.sceneTriggers);

        var group = groupInstance.getLuaGroup();
        var toCreate = new ArrayList<GameEntity>();
        toCreate.addAll(getGadgetsInGroupSuite(groupInstance, suite));
        toCreate.addAll(getMonstersInGroupSuite(groupInstance, suite));
        if (entities != null) entities.addAll(toCreate);
        else this.addEntities(toCreate);

        registerRegionInGroupSuite(group, suite);
    }

    public void refreshGroupSuite(SceneGroupInstance groupInstance, SceneSuite suite) {
        // we added trigger first
        registerTrigger(suite.sceneTriggers);

        var group = groupInstance.getLuaGroup();
        var toCreate = new ArrayList<GameEntity>();
        toCreate.addAll(getGadgetsInGroupSuite(groupInstance, suite));
        toCreate.addAll(getMonstersInGroupSuite(groupInstance, suite));
        addEntities(toCreate);

        registerRegionInGroupSuite(group, suite);
    }

    public void removeGroupSuite(SceneGroup group, SceneSuite suite) {
        cancelGroupMonsterSpawns(group.id);
        deregisterTrigger(suite.sceneTriggers);
        removeMonstersInGroup(group, suite);
        removeGadgetsInGroup(group, suite);

        suite.sceneRegions.forEach(this::deregisterRegion);
    }

    public void killGroupSuite(SceneGroup group, SceneSuite suite) {
        cancelGroupMonsterSpawns(group.id);
        deregisterTrigger(suite.sceneTriggers);

        killMonstersInGroup(group, suite);
        killGadgetsInGroup(group, suite);

        suite.sceneRegions.forEach(this::deregisterRegion);
    }

    public void startMonsterTideInGroup(
            String source, SceneGroup group, Integer[] ordersConfigId, int tideCount, int sceneLimit) {
        startMonsterTideInGroup(source, group, ordersConfigId, tideCount, sceneLimit, sceneLimit);
    }

    public int startMonsterTideInGroup(String source, SceneGroup group, Integer[] order,
            int total, int minimum, int maximum) {
        synchronized (scene) {
            if (group == null || !allowsGroupCall(group) || group.monsters == null
                    || source == null || source.isBlank() || order == null || order.length == 0
                    || total < 0 || minimum <= 0 || maximum < minimum || maximum > order.length)
                return -1;
            var identifiers = new HashSet<Integer>();
            int free = 0;
            for (var id : order) {
                if (id == null || id <= 0 || !identifiers.add(id) || !group.monsters.containsKey(id))
                    return -1;
                if (scene.getEntityByConfigId(id, group.id) == null) free++;
            }
            if (free < (total == 0 ? maximum : Math.min(total, maximum))) return -1;
            var key = new MonsterTideKey(group.id, source);
            var previous = monsterTides.get(key);
            if (previous != null) {
                if (!previous.canRetire()) return -1;
                previous.unload();
                monsterTides.remove(key, previous);
            }
            var tide = new ScriptMonsterTideService(this, source, group, total, minimum, maximum, order);
            monsterTides.put(key, tide);
            try {
                if (tide.start()) { scriptMonsterTideService = tide; return 0; }
            } catch (RuntimeException failure) {
                Grasscutter.getLogger().error("Monster tide {} failed in group {}", source, group.id, failure);
            }
            monsterTides.remove(key, tide);
            tide.unload();
            return -1;
        }
    }

    public ScriptMonsterTideService getMonsterTide(int groupId, String source) {
        synchronized (scene) { return monsterTides.get(new MonsterTideKey(groupId, source)); }
    }

    public int killMonsterTide(int groupId, String source) {
        synchronized (scene) {
            var tide = monsterTides.remove(new MonsterTideKey(groupId, source));
            if (tide == null) return -1;
            tide.unload();
            if (scriptMonsterTideService == tide) scriptMonsterTideService = null;
            return 0;
        }
    }

    public void stopMonsterTides(SceneGroup group) {
        synchronized (scene) {
            for (var tide : List.copyOf(monsterTides.values()))
                if (tide.getGroup() == group) killMonsterTide(group.id, tide.getSource());
        }
    }

    public void tickMonsterTides() {
        synchronized (scene) {
            for (var tide : List.copyOf(monsterTides.values()))
                if (tide.canRetire()) killMonsterTide(tide.getGroup().id, tide.getSource());
        }
    }

    public void unloadCurrentMonsterTide() {
        synchronized (scene) {
            for (var tide : List.copyOf(monsterTides.values()))
                killMonsterTide(tide.getGroup().id, tide.getSource());
        }
    }

    public void spawnMonstersByConfigId(SceneGroup group, int configId, int delayTime) {
        var activity = scene.getCrucibleSceneController();
        long ticket = activity.getLifecycle().ticket();
        long round = activity.currentRoundSerial();
        monsterSpawnQueue.spawn(group.id, delayTime, () -> {
            if (sceneGroups.get(group.id) != group) return;
            if (activity.owns(group.id) && delayTime > 0) {
                activity.runIfCurrent(ticket, round, () -> {
                    if (activity.isRoundActive(round)) spawnMonsterNow(group, configId);
                });
            } else spawnMonsterNow(group, configId);
        });
    }

    public void cancelGroupMonsterSpawns(int groupId) {
        monsterSpawnQueue.cancelGroup(groupId);
    }

    private void spawnMonsterNow(SceneGroup group, int configId) {
        var entity = scene.getEntityByConfigId(configId, group.id);
        if (entity != null && entity.getGroupId() == group.id) {
            Grasscutter.getLogger()
                    .debug("entity already exists failed in group {} with config {}", group.id, configId);
            return;
        }
        var monster = group.monsters == null ? null : group.monsters.get(configId);
        entity = monster == null ? null : createMonster(group.id, group.block_id, monster);
        if (entity != null) {
            getScene().addEntity(entity);
        } else {
            Grasscutter.getLogger()
                    .warn("failed to create entity with group {} and config {}", group.id, configId);
        }
    }
    // Events
    /** Run event 55 on the death thread while the exact monster is still in this scene. */
    public void onMonsterDieBeforeLeaveScene(EntityMonster monster, int attackerUid, int reason) {
        synchronized (scene) {
            if (monster == null || monster.getScene() != scene || monster.getGroupId() <= 0) return;
            var group = getLoadedGroupById(monster.getGroupId());
            if (group == null || !allowsGroupCall(group)
                    || monster.getMetaMonster() != null && monster.getMetaMonster().group != group) return;
            var battles = scene.getScenePlayBattleManager();
            var battleCurrent = battles.captureMonsterDeathScope(group.id);
            java.util.function.BooleanSupplier current = () -> allowsGroupCall(group)
                    && scene.getEntities().get(monster.getId()) == monster
                    && monster.isMonsterDeathScopeCurrent()
                    && battleCurrent.getAsBoolean();
            if (!current.getAsBoolean()) return;
            var event = new ScriptArgs(group.id, EventType.EVENT_MONSTER_DIE_BEFORE_LEAVE_SCENE,
                    monster.getConfigId(), attackerUid).setSourceEntityId(monster.getId())
                    .setParam3(reason).setUid(attackerUid);
            var data = monster.getMonsterData();
            event.param4 = data == null || data.getType() == null ? 0 : data.getType().getValue();
            var activity = scene.getCrucibleSceneController();
            long ticket = activity.getLifecycle().ticket(), round = activity.currentRoundSerial();
            long invitation = activity.invitationSerial();
            battles.withGroupLuaCall(null, group, () -> ScriptLoader.getScriptLib()
                    .withGroupContext(this, group, () -> {
                        if (current.getAsBoolean())
                            realCallEvent(event, ticket, round, invitation, current);
                        return 0;
                    }));
        }
    }

    public Future<?> callEvent(int groupId, int eventType) {
        return callEvent(new ScriptArgs(groupId, eventType));
    }

    public Future<?> callEvent(@Nonnull ScriptArgs params) {
        return callEvent(params, () -> true);
    }

    /** Recheck the originating round before queued Lua callbacks touch a reloaded group. */
    public Future<?> callEvent(@Nonnull ScriptArgs params, java.util.function.BooleanSupplier current) {
        return callEvent(params, current, false);
    }

    /** Monster-tide callbacks validate and execute atomically with tide replacement/cleanup. */
    public Future<?> callEvent(
            @Nonnull ScriptArgs params,
            java.util.function.BooleanSupplier current,
            boolean lockScene) {
        return callEvent(params, current, lockScene, null);
    }

    /** Runs the continuation after Lua has returned and its thread-local context is cleared. */
    public Future<?> callEvent(
            @Nonnull ScriptArgs params,
            java.util.function.BooleanSupplier current,
            boolean lockScene,
            Runnable after) {
        /**
         * We use ThreadLocal to trans SceneScriptManager context to ScriptLib, to avoid eval script
         * for every groups' trigger in every scene instances. But when callEvent is called in a
         * ScriptLib func, it may cause NPE because the inner call cleans the ThreadLocal so that
         * outer call could not get it. e.g. CallEvent -> set -> ScriptLib.xxx -> CallEvent -> set
         * -> remove -> NPE -> (remove) So we use thread pool to clean the stack to avoid this new
         * issue.
         */
        long activityTicket = scene.getCrucibleSceneController().getLifecycle().ticket();
        long activityRound = scene.getCrucibleSceneController().currentRoundSerial();
        long invitationSerial = scene.getCrucibleSceneController().invitationSerial();
        boolean historical =
                scene.getAsterMidSceneController().owns(params.group_id)
                        || scene.getAsterBigSceneController().owns(params.group_id);
        var origin = historical ? getLoadedGroupById(params.group_id) : null;
        java.util.function.BooleanSupplier guarded =
                () ->
                        !destroyed
                                && current.getAsBoolean()
                                && (!historical
                                        || origin != null
                                                && getLoadedGroupById(params.group_id) == origin
                                                && allowsGroupCall(origin));
        boolean atomicScene = lockScene || scene.getAsterBigSceneController().owns(params.group_id);
        return scene.getScenePlayBattleManager()
                .submitCallback(
                        params.group_id,
                        battleCurrent ->
                                eventExecutor.submit(
                                        () -> {
                                            java.util.function.BooleanSupplier applicable =
                                                    () ->
                                                            guarded.getAsBoolean()
                                                                    && battleCurrent.getAsBoolean();
                                            boolean delivered = false;
                                            if (atomicScene) {
                                                // A caller's eligibility callback may wait on work
                                                // which needs the scene monitor. Preflight it
                                                // outside
                                                // the monitor, then recheck identity atomically.
                                                if (!applicable.getAsBoolean()) return;
                                                synchronized (scene) {
                                                    if (applicable.getAsBoolean()) {
                                                        this.realCallEvent(
                                                                params,
                                                                activityTicket,
                                                                activityRound,
                                                                invitationSerial,
                                                                applicable);
                                                        delivered = true;
                                                    }
                                                }
                                            } else if (applicable.getAsBoolean()) {
                                                this.realCallEvent(
                                                        params,
                                                        activityTicket,
                                                        activityRound,
                                                        invitationSerial,
                                                        applicable);
                                                delivered = true;
                                            }
                                            // Never run Java settlement while holding the Lua scene
                                            // monitor.
                                            // A continuation may queue another event, but must not
                                            // wait for it.
                                            if (delivered
                                                    && after != null
                                                    && applicable.getAsBoolean()) after.run();
                                        }));
    }

    private void realCallEvent(@Nonnull ScriptArgs params, long activityTicket, long activityRound, long invitationSerial,
            java.util.function.BooleanSupplier current) {
        try {
            ScriptLoader.getScriptLib().setSceneScriptManager(this);

            var eventType = params.type;
            boolean regionEvent = eventType == EventType.EVENT_ENTER_REGION
                    || eventType == EventType.EVENT_LEAVE_REGION;
            // A callback may still be queued after its suite was replaced. The new region can
            // have the very same group and config IDs but belongs to a different entity.
            var source = regionEvent && params.source_eid != 0 ? regions.get(params.source_eid) : null;
            if (regionEvent && params.source_eid != 0 && (source == null
                    || source.getConfigId() != params.param1
                    || (params.group_id != 0 && source.getGroupId() != params.group_id))) return;
            int groupId = source == null ? params.group_id : source.getGroupId();
            var relevantTriggers =
                    switch (eventType) {
                        case EventType.EVENT_ENTER_REGION, EventType.EVENT_LEAVE_REGION -> this
                                .getTriggersByEvent(eventType)
                                .stream()
                                .filter(t -> groupId == 0 || t.currentGroup.id == groupId)
                                .filter(
                                        t ->
                                                (t.getName().length() <= 12
                                                                || t.getName().substring(13).equals(String.valueOf(params.param1)))
                                                        && (t.getSource().isEmpty()
                                                                || t.getSource().equals(params.getEventSource())))
                                .collect(Collectors.toSet());
                        default -> this.getTriggersByEvent(eventType).stream()
                                .filter(
                                        t -> params.getGroupId() == 0 || t.getCurrentGroup().id == params.getGroupId())
                                .filter(t -> eventType != EventType.EVENT_MONSTER_DIE_BEFORE_LEAVE_SCENE
                                        && eventType != EventType.EVENT_TIMER_EVENT
                                        || getLoadedGroupById(t.currentGroup.id) == t.currentGroup)
                                .filter(
                                        t -> (t.getSource().isEmpty() || t.getSource().equals(params.getEventSource())))
                                .collect(Collectors.toSet());
                    };

            for (SceneTrigger trigger : relevantTriggers) {
                if (!current.getAsBoolean()) return;
                var activity = scene.getCrucibleSceneController();
                if (activity.owns(trigger.currentGroup.id)) {
                    activity.runIfCurrent(activityTicket, activityRound, () -> {
                        if (!activity.allowsInvitationEvent(invitationSerial, eventType)) return;
                        if ((eventType == EventType.EVENT_ANY_MONSTER_DIE
                                || eventType == EventType.EVENT_MONSTER_DIE_BEFORE_LEAVE_SCENE
                                || eventType == EventType.EVENT_GADGET_LUA_NOTIFY
                                || eventType == EventType.EVENT_GADGET_PLAY_START
                                || eventType == EventType.EVENT_GADGET_PLAY_START_CD)
                                && !activity.isRoundActive(activityRound)) return;
                        if ((eventType == EventType.EVENT_ENTER_REGION || eventType == EventType.EVENT_LEAVE_REGION)
                                && params.source_eid != 0 && !regions.containsKey(params.source_eid)) return;
                        if (sceneGroups.get(trigger.currentGroup.id) == trigger.currentGroup)
                            handleEventForTrigger(params, trigger, current);
                    });
                } else handleEventForTrigger(params, trigger, current);
            }
        } catch (Throwable throwable) {
            Grasscutter.getLogger()
                    .error("Condition Trigger " + params.type + " triggered exception", throwable);
        } finally {
            // make sure it is removed
            ScriptLoader.getScriptLib().removeSceneScriptManager();
        }
    }

    private boolean handleEventForTrigger(ScriptArgs params, SceneTrigger trigger,
            java.util.function.BooleanSupplier current) {
        Grasscutter.getLogger()
                .trace("checking trigger {} for event {}", trigger.getName(), params.type);
        try {
            // setup execution
            ScriptLoader.getScriptLib().setCurrentGroup(trigger.currentGroup);
            ScriptLoader.getScriptLib().setCurrentCallParams(params);

            if (evaluateTriggerCondition(trigger, params) && current.getAsBoolean()) {
                callTrigger(trigger, params);
                return true;
            } else {
                Grasscutter.getLogger()
                        .trace("Condition Trigger {} returned false", trigger.getCondition());
            }
            // TODO some ret do not bool
            return false;
        } catch (Throwable ex) {
            Grasscutter.getLogger()
                    .error("Condition Trigger " + trigger.getName() + " triggered exception", ex);
            return false;
        } finally {
            ScriptLoader.getScriptLib().removeCurrentGroup();
            ScriptLoader.getScriptLib().removeCurrentCallParams();
        }
    }

    private boolean evaluateTriggerCondition(SceneTrigger trigger, ScriptArgs params) {
        Grasscutter.getLogger()
                .trace(
                        "Call Condition Trigger {}, [{},{},{}], source_eid {}, target_eid {}",
                        trigger.getCondition(),
                        params.param1,
                        params.param2,
                        params.param3,
                        params.source_eid,
                        params.target_eid);
        LuaValue ret = this.callScriptFunc(trigger.getCondition(), trigger.currentGroup, params);
        return ret.isboolean() && ret.checkboolean();
    }

    private void callTrigger(SceneTrigger trigger, ScriptArgs params) {
        // the SetGroupVariableValueByGroup in tower need the param to record the first stage time
        ongoingTriggers.add(trigger);
        try {
            var ret = this.callScriptFunc(trigger.getAction(), trigger.currentGroup, params);
            // A trigger registered before this manager saw it has no counter yet
            var invocationsCounter =
                    triggerInvocations.computeIfAbsent(new TriggerKey(trigger), key -> new AtomicInteger());
            var invocations = invocationsCounter.incrementAndGet();
            Grasscutter.getLogger().trace("Call Action Trigger {}", trigger.getAction());

            var activeChallenge = scene.getChallenge();
            if (activeChallenge != null) {
                activeChallenge.onGroupTriggerDeath(trigger);
            }

            var event = trigger.getEvent();
            if (event == EventType.EVENT_ENTER_REGION || event == EventType.EVENT_LEAVE_REGION) {
                // Lua may have removed the source or changed scenes. Only the avatar that
                // crossed this boundary can advance its owner's quest.
                var source = regions.get(params.source_eid);
                if (source != null && source.getConfigId() == params.param1
                        && source.getGroupId() == trigger.currentGroup.id
                        && scene.getEntities().get(params.target_eid) instanceof EntityAvatar avatar) {
                    var player = avatar.getPlayer();
                    if (player != null && player.getScene() == scene && scene.getPlayers().contains(player)) {
                        if (event == EventType.EVENT_ENTER_REGION) player.onEnterRegion(source.getMetaRegion());
                        else player.onLeaveRegion(source.getMetaRegion());
                    }
                }
            }

            // always deregister on error, otherwise only if the count is reached
            // or the trigger should be preserved after a RefreshGroup call
            if (trigger.isPreserved()) {
                trigger.setPreserved(false);
            } else if (ret.isboolean() && !ret.checkboolean()
                    || ret.isint() && ret.checkint() != 0
                    || trigger.getTrigger_count() > 0 && invocations >= trigger.getTrigger_count()) {
                deregisterTrigger(trigger);
            }
        } finally {
            ongoingTriggers.remove(trigger);
        }
    }

    private LuaValue callScriptFunc(String funcName, SceneGroup group, ScriptArgs params) {
        LuaValue funcLua = null;
        if (funcName != null && !funcName.isEmpty()) {
            funcLua = (LuaValue) group.getBindings().get(funcName);
        }

        LuaValue ret = LuaValue.TRUE;

        if (funcLua != null) {
            LuaValue args = LuaValue.NIL;

            if (params != null) {
                args = CoerceJavaToLua.coerce(params);
            }

            ret = safetyCall(funcName, funcLua, args, group);
        }
        return ret;
    }

    public LuaValue safetyCall(String name, LuaValue func, LuaValue args, SceneGroup group) {
        try {
            var params = args.touserdata(ScriptArgs.class);
            var context =
                    params instanceof ScriptArgs event
                            ? ScriptLoader.getScriptLib().createEventContext(event, group)
                            : ScriptLoader.getScriptLibLua();
            return func.call(context, args);
        } catch (RuntimeException error) {
            // LuaError, but also the odd crash inside luaj's own traceback builder, which used to
            // escape a method whose whole job is to contain script failures
            ScriptLib.logger.error(
                    "[LUA] call trigger failed in group {} with {},{}", group.id, name, args, error);
            return LuaValue.valueOf(-1);
        }
    }

    public ScriptMonsterTideService getScriptMonsterTideService() {
        return scriptMonsterTideService;
    }

    public ScriptMonsterSpawnService getScriptMonsterSpawnService() {
        return scriptMonsterSpawnService;
    }

    public EntityGadget createGadget(int groupId, int blockId, SceneGadget g) {
        return createGadget(groupId, blockId, g, g.state);
    }

    public EntityGadget createGadget(int groupId, int blockId, SceneGadget g, int state) {
        if (g == null || !allowsActivityEntity(groupId, g.group)) return null;
        if (!scene.getAsterSceneController().allowsGadget(groupId, g)) return null;
        if (!scene.getAsterMidSceneController().allowsGadget(groupId, g)) return null;
        if (g.isOneoff) {
            var hasEntity =
                    getScene().getEntities().values().stream()
                            .filter(e -> e instanceof EntityGadget)
                            .filter(e -> e.getGroupId() == g.group.id)
                            .filter(e -> e.getConfigId() == g.config_id)
                            .findFirst();
            if (hasEntity.isPresent()) {
                return null;
            }
        }
        EntityGadget entity = new EntityGadget(getScene(), g.gadget_id, g.pos);

        if (entity.getGadgetData() == null) {
            return null;
        }

        entity.setBlockId(blockId);
        entity.setConfigId(g.config_id);
        entity.setGroupId(groupId);
        entity.getRotation().set(g.rot);
        entity.setState(scene.getAsterMidSceneController().initialState(groupId, g, state));

        entity.setPointType(g.point_type);
        entity.setRouteConfig(BaseRoute.fromSceneGadget(g));
        entity.setMetaGadget(g);
        entity.buildContent();

        return entity;
    }

    public EntityNPC createNPC(SceneNPC npc, int blockId, int suiteId) {
        return new EntityNPC(getScene(), npc, blockId, suiteId);
    }

    /** Same as {@link #createMonster}, but the caller chooses where it appears. Backs ScriptLib. */
    public EntityMonster createMonsterByConfigIdByPos(
            SceneGroup group, int configId, Position pos, Position rot) {
        synchronized (scene) {
            if (group == null || group.monsters == null) return null;
            if (!allowsActivityEntity(group.id, group)) return null;

            var monster = group.monsters.get(configId);
            if (monster == null) {
                Grasscutter.getLogger()
                        .warn("Could not find monster config {} in group {}.", configId, group.id);
                return null;
            }

            if (!scene.getDungeonBossCleanup().allowsMonsterCreation(monster.monster_id))
                return null;
            var data = GameData.getMonsterDataMap().get(monster.monster_id);
            if (data == null) return null;

            var level =
                    scene.getAsterMidSceneController()
                            .monsterLevel(
                                    group.id,
                                    getScene()
                                            .getLevelForMonster(monster.config_id, monster.level));
            var entity =
                    new EntityMonster(
                            getScene(),
                            data,
                            pos != null ? pos : monster.pos,
                            rot != null ? rot : monster.rot,
                            level);
            entity.setGroupId(group.id);
            entity.setBlockId(group.block_id);
            entity.setConfigId(monster.config_id);
            entity.setPoseId(monster.pose_id);
            entity.setMetaMonster(monster);

            this.getScriptMonsterSpawnService()
                    .onMonsterCreatedListener
                    .forEach(action -> action.onNotify(entity));

            return entity;
        }
    }

    public EntityMonster createMonster(int groupId, int blockId, SceneMonster monster) {
        synchronized (scene) {
            if (monster == null || !allowsActivityEntity(groupId, monster.group)) {
                return null;
            }

            if (!scene.getDungeonBossCleanup().allowsMonsterCreation(monster.monster_id))
                return null;
            var data = GameData.getMonsterDataMap().get(monster.monster_id);

            if (data == null) {
                return null;
            }

            // Calculate level
            int level =
                    scene.getAsterMidSceneController()
                            .monsterLevel(
                                    groupId,
                                    getScene()
                                            .getLevelForMonster(monster.config_id, monster.level));

            // Spawn mob
            EntityMonster entity =
                    new EntityMonster(getScene(), data, monster.pos, monster.rot, level);
            entity.setGroupId(groupId);
            entity.setBlockId(blockId);
            entity.setConfigId(monster.config_id);
            entity.setPoseId(monster.pose_id);
            entity.setMetaMonster(monster);

            this.getScriptMonsterSpawnService()
                    .onMonsterCreatedListener
                    .forEach(action -> action.onNotify(entity));

            return entity;
        }
    }

    public void addEntity(GameEntity gameEntity) {
        getScene().addEntity(gameEntity);
    }

    public void meetEntities(List<? extends GameEntity> gameEntity) {
        getScene().addEntities(gameEntity, VisionTypeOuterClass.VisionType.VisionType_VISION_MEET);
    }

    public void addEntities(List<? extends GameEntity> gameEntity) {
        getScene().addEntities(gameEntity);
    }

    public void removeEntities(List<? extends GameEntity> gameEntity) {
        getScene()
                .removeEntities(
                        gameEntity.stream().map(e -> (GameEntity) e).collect(Collectors.toList()),
                        VisionTypeOuterClass.VisionType.VisionType_VISION_REFRESH);
    }

    public RTree<SceneBlock, Geometry> getBlocksIndex() {
        return meta.sceneBlockIndex;
    }

    public void removeMonstersInGroup(SceneGroup group) {
        var configSet =
                group.monsters.values().stream().map(m -> m.config_id).collect(Collectors.toSet());
        var toRemove =
                getScene().getEntities().values().stream()
                        .filter(e -> e instanceof EntityMonster)
                        .filter(e -> e.getGroupId() == group.id)
                        .filter(e -> configSet.contains(e.getConfigId()))
                        .toList();

        getScene().removeEntities(toRemove, VisionTypeOuterClass.VisionType.VisionType_VISION_MISS);
    }

    public void removeMonstersInGroup(SceneGroup group, SceneSuite suite) {
        var configSet = suite.sceneMonsters.stream().map(m -> m.config_id).collect(Collectors.toSet());
        var toRemove =
                getScene().getEntities().values().stream()
                        .filter(e -> e instanceof EntityMonster)
                        .filter(e -> e.getGroupId() == group.id)
                        .filter(e -> configSet.contains(e.getConfigId()))
                        .toList();

        getScene().removeEntities(toRemove, VisionTypeOuterClass.VisionType.VisionType_VISION_MISS);
    }

    public void removeGadgetsInGroup(SceneGroup group, SceneSuite suite) {
        var configSet = suite.sceneGadgets.stream().map(m -> m.config_id).collect(Collectors.toSet());
        var toRemove =
                getScene().getEntities().values().stream()
                        .filter(e -> e instanceof EntityGadget)
                        .filter(e -> e.getGroupId() == group.id)
                        .filter(e -> configSet.contains(e.getConfigId()))
                        .toList();

        getScene().removeEntities(toRemove, VisionTypeOuterClass.VisionType.VisionType_VISION_MISS);
    }

    public void killMonstersInGroup(SceneGroup group, SceneSuite suite) {
        var configSet = suite.sceneMonsters.stream().map(m -> m.config_id).collect(Collectors.toSet());
        var toRemove =
                getScene().getEntities().values().stream()
                        .filter(e -> e instanceof EntityMonster)
                        .filter(e -> e.getGroupId() == group.id)
                        .filter(e -> configSet.contains(e.getConfigId()))
                        .toList();

        toRemove.forEach(getScene()::killEntity);
    }

    public void killGadgetsInGroup(SceneGroup group, SceneSuite suite) {
        var configSet = suite.sceneGadgets.stream().map(m -> m.config_id).collect(Collectors.toSet());
        var toRemove =
                getScene().getEntities().values().stream()
                        .filter(e -> e instanceof EntityGadget)
                        .filter(e -> e.getGroupId() == group.id)
                        .filter(e -> configSet.contains(e.getConfigId()))
                        .toList();

        toRemove.forEach(getScene()::killEntity);
    }

    public int createGroupTimerEvent(int groupID, String source, double time) {
        if (groupID <= 0 || source == null || source.isBlank() || !Double.isFinite(time)
                || time < 0 || Math.ceil(time) > Integer.MAX_VALUE) return -1;
        synchronized (scene) {
            if (destroyed) return -1;
            var group = getGroupById(groupID);
            if (group == null || !allowsGroupCall(group) || group.triggers == null
                    || group.triggers.values().stream().noneMatch(trigger ->
                        trigger.getEvent() == EVENT_TIMER_EVENT && source.equals(trigger.getSource()))) return -1;
            var battleCurrent = scene.getScenePlayBattleManager().captureGroupCallbackScope(groupID);
            var activity = scene.getCrucibleSceneController();
            long activityTicket = activity.getLifecycle().ticket();
            long activityRound = activity.currentRoundSerial();
            var timer = new GroupTimer(group, source, () -> battleCurrent.getAsBoolean()
                    && (!activity.owns(groupID) || activity.getLifecycle().isCurrent(activityTicket)
                        && activity.currentRoundSerial() == activityRound));
            cancelGroupTimerEvent(groupID, source);
            activeGroupTimers.put(new GroupTimerKey(groupID, source), timer);
            timer.taskId = scene.getScheduler().scheduleDelayedTask(() -> fireGroupTimer(timer),
                    (int) Math.ceil(time));
            return 0;
        }
    }

    public int cancelGroupTimerEvent(int groupID, String source) {
        if (groupID <= 0 || source == null || source.isBlank()) return -1;
        synchronized (scene) {
            var timer = activeGroupTimers.remove(new GroupTimerKey(groupID, source));
            if (timer != null) stopGroupTimer(timer);
            return 0;
        }
    }

    public void cancelGroupTimers(int groupId) {
        stopTimeAxesForGroup(groupId);
        cancelGroupTimerTasks(groupId);
    }

    private void cancelGroupTimerTasks(int groupId) {
        synchronized (scene) {
            activeGroupTimers.keySet().stream().filter(key -> key.groupId == groupId)
                    .toList().forEach(key -> stopGroupTimer(activeGroupTimers.remove(key)));
        }
    }

    private void stopGroupTimer(GroupTimer timer) {
        timer.valid = false;
        scene.getScheduler().cancelTask(timer.taskId);
        if (timer.callback != null && !timer.executing) timer.callback.cancel(false);
    }

    private boolean isCurrentGroupTimer(GroupTimer timer) {
        return timer.valid && !destroyed
                && activeGroupTimers.get(new GroupTimerKey(timer.group.id, timer.source)) == timer
                && allowsGroupCall(timer.group) && timer.roundCurrent.getAsBoolean();
    }

    private void fireGroupTimer(GroupTimer timer) {
        synchronized (scene) {
            if (!isCurrentGroupTimer(timer) || timer.fired) return;
            var activity = scene.getCrucibleSceneController();
            if (activity.owns(timer.group.id) && !activity.isRoundActive(activity.currentRoundSerial())) {
                activeGroupTimers.remove(new GroupTimerKey(timer.group.id, timer.source), timer);
                stopGroupTimer(timer);
                return;
            }
            timer.fired = true;
            try {
                timer.callback = callEvent(new ScriptArgs(timer.group.id, EVENT_TIMER_EVENT)
                        .setEventSource(timer.source), () -> {
                            if (!isCurrentGroupTimer(timer)
                                    || activity.owns(timer.group.id)
                                        && !activity.isRoundActive(activity.currentRoundSerial())) return false;
                            timer.executing = true;
                            return true;
                        }, true);
            } catch (RuntimeException failure) {
                activeGroupTimers.remove(new GroupTimerKey(timer.group.id, timer.source), timer);
                stopGroupTimer(timer);
                Grasscutter.getLogger().error("Group timer {} failed in group {}", timer.source,
                        timer.group.id, failure);
            }
        }
    }

    /** Release completed callbacks without deleting a new timer created by the same Lua action. */
    public void tickGroupTimers() {
        synchronized (scene) {
            for (var timer : List.copyOf(activeGroupTimers.values())) {
                if (!isCurrentGroupTimer(timer)
                        || timer.fired && timer.callback != null && timer.callback.isDone()) {
                    activeGroupTimers.remove(new GroupTimerKey(timer.group.id, timer.source), timer);
                    stopGroupTimer(timer);
                }
            }
        }
    }

    private boolean allowsActivityEntity(int groupId, SceneGroup group) {
        var activity = scene.getCrucibleSceneController();
        return (!activity.owns(groupId) || (activity.allows(groupId) && sceneGroups.get(groupId) == group))
                && (!scene.getAsterSceneController().owns(groupId) || scene.getAsterSceneController().allows(group))
                && (!scene.getAsterMidSceneController().owns(groupId) || scene.getAsterMidSceneController().allows(group))
                && (!scene.getAsterBigSceneController().owns(groupId) || scene.getAsterBigSceneController().allows(group));
    }

    /** Death callbacks can leave a corpse mapped while another monster uses the same config. */
    public boolean isClearedGroupMonsters(int groupId) {
        val groupInstance = getGroupInstanceById(groupId);
        if (groupInstance == null || groupInstance.getLuaGroup() == null) return false;

        val monsters = groupInstance.getLuaGroup().monsters;

        if (monsters == null || monsters.isEmpty()) return true;

        var declaredConfigs = new HashSet<Integer>();
        for (var monster : monsters.values()) {
            if (monster == null) return false;
            declaredConfigs.add(monster.config_id);
        }

        // Inspect all matches: a dead first match must not hide a living replacement.
        return scene.getEntities().values().stream()
                .noneMatch(
                        entity ->
                                entity instanceof EntityMonster
                                        && entity.getGroupId() == groupId
                                        && declaredConfigs.contains(entity.getConfigId())
                                        && !entity.isDead());
    }

    /**
     * Registers a new time axis for this scene. Starts the time axis after.
     *
     * @param timeAxis The time axis.
     */
    public void initTimeAxis(SceneTimeAxis timeAxis) {
        tryInitTimeAxis(timeAxis);
    }

    public boolean tryInitTimeAxis(SceneTimeAxis axis) {
        if (axis.getHandle() != this) throw new IllegalArgumentException("Time axis belongs to another scene");
        SceneTimeAxis previous = null;
        boolean accepted;
        synchronized (timeAxis) {
            accepted = !destroyed;
            if (accepted) previous = timeAxis.put(timeAxisKey(axis), axis);
        }
        // Never hold the registration monitor while stopping or executing a timeline.
        if (!accepted) axis.stop();
        else if (previous != null && previous != axis) previous.stop();
        return accepted;
    }

    private static TimeAxisKey timeAxisKey(SceneTimeAxis axis) {
        return new TimeAxisKey(axis.getGroupId(), axis.getIdentifier());
    }

    boolean isCurrentTimeAxis(SceneTimeAxis axis) {
        return !destroyed && timeAxis.get(timeAxisKey(axis)) == axis;
    }

    void finishTimeAxis(SceneTimeAxis axis) {
        timeAxis.remove(timeAxisKey(axis), axis);
    }

    CompletableFuture<Void> callTimeAxisEvent(SceneTimeAxis axis, ScriptArgs params) {
        long activityTicket = scene.getCrucibleSceneController().getLifecycle().ticket();
        long activityRound = scene.getCrucibleSceneController().currentRoundSerial();
        long invitationSerial = scene.getCrucibleSceneController().invitationSerial();
        return CompletableFuture.runAsync(() -> {
            if (!axis.isStopped() && isCurrentTimeAxis(axis))
                realCallEvent(params, activityTicket, activityRound, invitationSerial, () -> true);
        }, eventExecutor);
    }

    /**
     * Terminates a time axis.
     *
     * @param identifier The identifier of the time axis.
     */
    public void stopTimeAxis(String identifier) {
        // Compatibility for Java callers without Lua's implicit current group.
        timeAxis.values().stream().filter(axis -> axis.getIdentifier().equals(identifier))
                .toList().forEach(SceneTimeAxis::stop);
    }

    public void stopTimeAxis(int groupId, String identifier) {
        var axis = timeAxis.get(new TimeAxisKey(groupId, identifier));
        if (axis != null) axis.stop();
    }

    private void stopTimeAxesForGroup(int groupId) {
        timeAxis.values().stream().filter(axis -> axis.getGroupId() == groupId)
                .toList().forEach(SceneTimeAxis::stop);
    }

    public void onDestroy() {
        synchronized (scene) {
            destroyed = true;
            isInit = false;
            unloadCurrentMonsterTide();
            activeGroupTimers.values().forEach(this::stopGroupTimer);
            activeGroupTimers.clear();
        }
        initialization.complete(false);
        scene.getSealBattleManager().close();
        scene.getScenePlayBattleManager().close();
        List<SceneTimeAxis> axes;
        synchronized (timeAxis) {
            axes = new ArrayList<>(timeAxis.values());
            timeAxis.clear();
        }
        axes.forEach(SceneTimeAxis::stop);
    }
}
