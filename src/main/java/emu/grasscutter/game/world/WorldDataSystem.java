package emu.grasscutter.game.world;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.*;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.data.excels.world.WorldLevelData;
import emu.grasscutter.game.entity.gadget.chest.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.SceneType;
import emu.grasscutter.net.proto.InvestigationMonsterOuterClass.InvestigationMonster;
import emu.grasscutter.net.proto._InvestigationMonsterConfigOuterClass._InvestigationMonsterConfig;
import emu.grasscutter.net.proto._InvestigationMonsterDetailOuterClass._InvestigationMonsterDetail;
import emu.grasscutter.scripts.ScriptLoader;
import emu.grasscutter.scripts.data.*;
import emu.grasscutter.server.game.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import org.luaj.vm2.LuaError;

public class WorldDataSystem extends BaseGameSystem {
    private final Map<String, ChestInteractHandler> chestInteractHandlerMap; // chestType-Handler
    private final Map<String, SceneGroup> sceneInvestigationGroupMap; // <sceneId_groupId, Group>
    private final Map<Integer, Integer> alternateWorldScenes = new ConcurrentHashMap<>();

    public WorldDataSystem(GameServer server) {
        super(server);
        this.chestInteractHandlerMap = new HashMap<>();
        this.sceneInvestigationGroupMap = new ConcurrentHashMap<>();

        loadChestConfig();
    }

    public synchronized void loadChestConfig() {
        // set the special chest first
        chestInteractHandlerMap.put("SceneObj_Chest_Flora", new BossChestInteractHandler());

        try {
            DataLoader.loadList("ChestReward.json", ChestReward.class)
                    .forEach(
                            reward ->
                                    reward
                                            .getObjNames()
                                            .forEach(
                                                    name ->
                                                            chestInteractHandlerMap.computeIfAbsent(
                                                                    name, x -> new NormalChestInteractHandler(reward))));
        } catch (Exception e) {
            Grasscutter.getLogger().error("Unable to load chest reward config.", e);
        }
    }

    public Map<String, ChestInteractHandler> getChestInteractHandlerMap() {
        return chestInteractHandlerMap;
    }

    public RewardPreviewData getRewardByBossId(int monsterId) {
        var investigationMonsterData =
                GameData.getInvestigationMonsterDataMap().values().parallelStream()
                        .filter(imd -> imd.getMonsterIdList() != null && !imd.getMonsterIdList().isEmpty())
                        .filter(imd -> imd.getMonsterIdList().contains(monsterId))
                        .findFirst();

        return investigationMonsterData
                .map(
                        monsterData -> GameData.getRewardPreviewDataMap().get(monsterData.getRewardPreviewId()))
                .orElse(null);
    }

    private boolean hasInvestigationGroup(int sceneId, int groupId) {
        return sceneInvestigationGroupMap.containsKey(sceneId + "_" + groupId)
                || ScriptLoader.hasScript(SceneGroup.scriptPath(sceneId, groupId));
    }

    /** A handbook city can list groups from other world maps. Never enter those scenes to query them. */
    private int investigationScene(int preferred, int groupId) {
        if (hasInvestigationGroup(preferred, groupId)) return preferred;
        // A group can occur in multiple scenes. Only choose an alternative when unique,
        // and remember unavailable groups so subsequent requests do not rescan all maps.
        return alternateWorldScenes.computeIfAbsent(groupId, id -> {
            int found = 0;
            for (var scene : GameData.getSceneDataMap().values()) {
                if (scene == null || scene.getSceneType() != SceneType.SCENE_WORLD
                        || scene.getId() <= 0 || !hasInvestigationGroup(scene.getId(), id)) continue;
                if (found != 0 && found != scene.getId()) return 0;
                found = scene.getId();
            }
            return found;
        });
    }

    private SceneGroup getInvestigationGroup(int sceneId, int groupId) {
        var key = sceneId + "_" + groupId;
        try {
            return sceneInvestigationGroupMap.computeIfAbsent(
                    key, ignored -> SceneGroup.of(groupId).load(sceneId));
        } catch (LuaError error) {
            Grasscutter.getLogger()
                    .warn("Could not load investigation group {} in scene {}", groupId, sceneId, error);
            return null;
        }
    }

    public int getMonsterLevel(SceneMonster monster, World world) {
        if (world == null) return monster.level;
        WorldLevelData level = GameData.getWorldLevelDataMap().get(world.getWorldLevel());
        return level == null ? monster.level : Math.max(monster.level, level.getMonsterLevel());
    }

    // The lists are alternatives. A group's first configured species need not be present.
    private static SceneMonster findTarget(SceneGroup group, List<Integer> monsterIds) {
        if (group == null || group.monsters == null) return null;
        for (int monsterId : monsterIds) {
            var match = group.monsters.values().stream()
                    .filter(m -> m.monster_id == monsterId && m.pos != null)
                    .min(Comparator.comparingInt(m -> m.config_id));
            if (match.isPresent()) return match.get();
        }
        return null;
    }

    private InvestigationMonster getInvestigationMonster(
            Player player, int sceneId, InvestigationMonsterData data) {
        var row = InvestigationMonster.newBuilder().setId(data.getId()).setCityId(data.getCityId());
        if (data.getUnlockParentQuestId() > 0) {
            var required = player.getQuestManager().getMainQuestById(data.getUnlockParentQuestId());
            if (required == null || !required.isFinished()) {
                return row.setLockState(InvestigationMonster.LockState.LockState_LOCK_QUEST).build();
            }
        }
        if (data.getGroupIdList() == null || data.getMonsterIdList() == null
                || data.getMonsterIdList().isEmpty()) return null;

        for (var groupId : data.getGroupIdList()) {
            if (groupId == null || groupId <= 0) continue;
            int targetScene = investigationScene(sceneId, groupId);
            if (targetScene == 0) continue;
            var group = getInvestigationGroup(targetScene, groupId);
            var monster = findTarget(group, data.getMonsterIdList());
            if (monster == null) continue;

            var detail = _InvestigationMonsterDetail.newBuilder()
                    .setMonsterConfig(_InvestigationMonsterConfig.newBuilder()
                            .setSceneId(targetScene)
                            .setGroupId(groupId)
                            .setMonsterId(monster.monster_id))
                    .setLevel(getMonsterLevel(monster, player.getWorld()))
                    .setIsAlive(true)
                    .setPos(monster.pos.toProto());
            if ("Boss".equals(data.getMonsterCategory()) && group.gadgets != null) {
                group.gadgets.values().stream()
                        .map(g -> g.boss_chest)
                        .filter(chest -> chest != null && chest.monster_config_id == monster.config_id)
                        .findFirst()
                        .ifPresent(chest -> detail.setResin(chest.resin).setMaxBossChestNum(chest.take_num));
            }
            return row.addInvestigationMonsterDetailList(detail).build();
        }
        return null;
    }

    public List<InvestigationMonster> getInvestigationMonstersByCityId(Player player, int cityId) {
        var city = GameData.getCityDataMap().get(cityId);
        if (city == null) return List.of();
        int sceneId = city.getSceneId();
        if (sceneId <= 0) return List.of();

        // Load each group's script on the request thread and keep the response order stable.
        return GameData.getInvestigationMonsterDataMap().values().stream()
                .filter(data -> data.getCityId() == cityId)
                .sorted(Comparator.comparingInt(InvestigationMonsterData::getId))
                .map(data -> getInvestigationMonster(player, sceneId, data))
                .filter(Objects::nonNull)
                .toList();
    }
}
