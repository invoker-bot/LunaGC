package emu.grasscutter.game.dungeons;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.dungeon.*;
import emu.grasscutter.game.activity.trialavatar.TrialAvatarActivityHandler;
import emu.grasscutter.game.dungeons.challenge.WorldChallenge;
import emu.grasscutter.game.dungeons.dungeon_results.BaseDungeonResult;
import emu.grasscutter.game.dungeons.enums.DungeonPassConditionType;
import emu.grasscutter.game.dungeons.enums.DungeonSubType;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.inventory.RewardCapacity;
import emu.grasscutter.game.player.InvestigationHandbook;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.*;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.game.world.*;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.event.player.PlayerFinishDungeonEvent;
import emu.grasscutter.server.packet.send.*;
import it.unimi.dsi.fastutil.ints.*;
import java.util.*;
import javax.annotation.Nullable;
import lombok.*;

/**
 * TODO handle time limits TODO handle respawn points TODO handle team wipes and respawns TODO check
 * monster level and levelConfigMap
 */
public final class DungeonManager {

    // Weekly-boss (trounce domain) economy: the first MAX_WEEKLY_BOSS_DISCOUNT_COUNT claims a
    // week cost WEEKLY_BOSS_DISCOUNTED_RESIN_COST, every claim after that costs WEEKLY_BOSS_RESIN_COST.
    public static final int MAX_WEEKLY_BOSS_DISCOUNT_COUNT = 3;
    public static final int WEEKLY_BOSS_DISCOUNTED_RESIN_COST = 30;
    public static final int WEEKLY_BOSS_RESIN_COST = 60;

    @Getter private final Scene scene;
    @Getter private final DungeonData dungeonData;
    @Getter private final DungeonPassConfigData passConfigData;

    @Getter private final int[] finishedConditions;
    private final IntSet rewardedPlayers = IntSets.synchronize(new IntOpenHashSet());
    private final IntSet claimingPlayers = IntSets.synchronize(new IntOpenHashSet());
    private final Set<Integer> activeDungeonWayPoints = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private boolean ended = false;
    private volatile BaseDungeonResult.DungeonEndReason pendingTowerEnd;
    private volatile boolean towerEndFinalized;
    private Runnable towerAfterEnd;
    private boolean towerExitDispatched;
    private volatile long towerCompletionGeneration;
    private volatile long towerLifecycle;
    private int newestWayPoint = 0;
    @Getter private int startSceneTime = 0;
    @Setter @Getter private boolean towerDungeon = false;

    // Remember only the borrowed instances granted by this dungeon, separately for each player.
    // Guarded by scene, including the team callbacks which mutate that scene.
    private final Map<Player, Map<Integer, Long>> grantedTrialAvatars = new HashMap<>();

    public DungeonManager(@NonNull Scene scene, @NonNull DungeonData dungeonData) {
        this.scene = scene;
        this.dungeonData = dungeonData;
        if (dungeonData.getPassCond() == 0) {
            this.passConfigData = new DungeonPassConfigData();
            this.passConfigData.setConds(new ArrayList<>());
        } else {
            this.passConfigData = GameData.getDungeonPassConfigDataMap().get(dungeonData.getPassCond());
        }
        this.finishedConditions = new int[this.passConfigData.getConds().size()];
    }

    public void triggerEvent(DungeonPassConditionType conditionType, int... params) {
        if (ended) {
            return;
        }
        for (int i = 0; i < passConfigData.getConds().size(); i++) {
            var cond = passConfigData.getConds().get(i);
            if (conditionType == cond.getCondType()) {
                if (getScene().getWorld().getServer().getDungeonSystem().triggerCondition(cond, params)) {
                    finishedConditions[i] = 1;
                }
            }
        }

        if (isFinishedSuccessfully()) {
            // Set ended now because calling EVENT_DUNGEON_SETTLE
            // during finishDungeon() may cause reentrance into
            // this function, leading to double settles.
            ended = true;
            finishDungeon();
        }
    }

    public boolean isFinishedSuccessfully() {
        if (passConfigData.getConds() == null) return false;
        return LogicType.calculate(passConfigData.getLogicType(), finishedConditions);
    }

    public boolean hasClaimedDomainReward(int uid) {
        return rewardedPlayers.contains(uid);
    }

    public int getLevelForMonster(int id) {
        if (isTowerDungeon() && !scene.getPlayers().isEmpty()) {
            // Tower dungeons have their own level setting in TowerLevelData. Monsters can be built
            // while the scene has no players yet, so fall through to the dungeon level there
            // instead of indexing an empty list.
            return scene.getPlayers().get(0).getTowerManager().getCurrentMonsterLevel();
        } else {
            // TODO should use levelConfigMap? and how?
            return dungeonData.getShowLevel();
        }
    }

    public boolean isWayPointActive(int pointId) {
        return activeDungeonWayPoints.contains(pointId);
    }

    public boolean activateRespawnPoint(int pointId) {
        val respawnPoint = GameData.getScenePointEntryById(scene.getId(), pointId);

        if (respawnPoint == null) {
            Grasscutter.getLogger().warn("trying to activate unknown respawn point {}", pointId);
            return false;
        }

        scene.broadcastPacket(
                new PacketDungeonWayPointNotify(
                        activeDungeonWayPoints.add(pointId), activeDungeonWayPoints));
        newestWayPoint = pointId;

        Grasscutter.getLogger().debug("[unimplemented respawn] activated respawn point {}", pointId);
        return true;
    }

    @Nullable public Position getRespawnLocation() {
        if (newestWayPoint == 0) { // validity is checked before setting it, so if != 0 its always valid
            return null;
        }
        var pointData = GameData.getScenePointEntryById(scene.getId(), newestWayPoint).getPointData();
        return pointData.getTranPos() != null ? pointData.getTranPos() : pointData.getPos();
    }

    public Position getRespawnRotation() {
        if (newestWayPoint == 0) { // validity is checked before setting it, so if != 0 its always valid
            return null;
        }
        val pointData = GameData.getScenePointEntryById(scene.getId(), newestWayPoint).getPointData();
        return pointData.getRot() != null ? pointData.getRot() : null;
    }

    public boolean getStatueDrops(Player player, boolean useCondensed, int groupId) {
        // Reserve before payment and inventory callbacks, both of which can re-enter this method.
        // Do not hold a dungeon lock while calling the player's managers or sending packets.
        int uid = player.getUid();
        if (!claimingPlayers.add(uid)) {
            return false;
        }
        try {
            return claimStatueDrops(player, useCondensed, groupId);
        } finally {
            claimingPlayers.remove(uid);
        }
    }

    private boolean claimStatueDrops(Player player, boolean useCondensed, int groupId) {
        if (!isFinishedSuccessfully()
                || dungeonData.getRewardPreviewData() == null
                || dungeonData.getRewardPreviewData().getPreviewItems().length == 0) {
            return false;
        }

        // Already rewarded
        if (rewardedPlayers.contains(player.getUid())) {
            return false;
        }

        // Build and validate the complete roll before spending either kind of resin. An empty or
        // unusable roll must leave this player's claim and weekly discount available for a retry.
        List<GameItem> rewards;
        var rewardOptions = Grasscutter.getConfig().server.game.gameOptions.dungeonRewards;
        try {
            rewards = new ArrayList<>(
                    DungeonDropRoller.roll(dungeonData, scene, player, useCondensed, rewardOptions));
            if (rewards.stream().anyMatch(item -> item == null || item.getItemId() <= 0
                    || item.getItemData() == null || item.getCount() < 0)) {
                return false;
            }
            rewards.removeIf(item -> item.getCount() == 0);
            if (rewards.isEmpty()) return false;
            DungeonRewardPolicy.apply(dungeonData, rewards, rewardOptions);
        } catch (RuntimeException invalid) {
            Grasscutter.getLogger().warn("Cannot build rewards for dungeon {}", dungeonData.getId(), invalid);
            return false;
        }
        var inventory = player.getInventory();
        synchronized (inventory) {
            boolean spendsCondensed = useCondensed && GAME_OPTIONS.resinOptions.resinUsage;
            if (!RewardCapacity.canReceive(player, rewards, spendsCondensed)
                    || !handleCost(player, useCondensed)) {
                return false;
            }
            // The same monitor protects capacity, payment and the entire batch from other writers.
            inventory.addItems(rewards, ActionReason.DungeonStatueDrop);
            rewardedPlayers.add(player.getUid());
            if (dungeonData.getSubType() == DungeonSubType.DUNGEON_SUB_BOSS) {
                player.setWeeklyBossChestNum(player.getWeeklyBossChestNum() + 1);
            }
        }

        try {
            player.sendPacket(new PacketGadgetAutoPickDropInfoNotify(rewards));
        } catch (RuntimeException notificationFailure) {
            Grasscutter.getLogger().warn("Cannot notify dungeon {} reward pickup for player {}",
                    dungeonData.getId(), player.getUid(), notificationFailure);
        }
        scene.getScriptManager().callEvent(new ScriptArgs(groupId, EventType.EVENT_DUNGEON_REWARD_GET));
        return true;
    }

    public boolean handleCost(Player player, boolean useCondensed) {
        int resinCost = dungeonData.getStatueCostCount() != 0 ? dungeonData.getStatueCostCount() : 20;

        // The 7.0.0 excel bills every weekly boss as free (statueCostID/statueCostCount are 0 on
        // all 66 rows), so the generic path below spends nothing and the boss could be looted
        // without limit. Officially the first 3 claims a week are discounted to 30 resin and the
        // rest cost 60, tracked per player and reset weekly.
        if (dungeonData.getSubType() == DungeonSubType.DUNGEON_SUB_BOSS) {
            return payWeeklyBoss(player, useCondensed);
        }

        if (resinCost == 0) {
            return true;
        }
        if (useCondensed) {
            // Check if condensed resin is usable here.
            // For this, we use the following logic for now:
            // The normal resin cost of the dungeon has to be 20.
            if (resinCost != 20) {
                return false;
            }

            // Spend the condensed resin and only proceed if the transaction succeeds.
            return player.getResinManager().useCondensedResin(1);
        } else if (dungeonData.getStatueCostID() == 106) {
            // Spend the resin and only proceed if the transaction succeeds.
            return player.getResinManager().useResin(resinCost);
        }
        return true;
    }

    /**
     * Charges a weekly-boss claim. The counter itself is bumped in {@link #getStatueDrops} once the
     * rewards are actually handed over, so a claim that fails to roll anything costs nothing.
     */
    private boolean payWeeklyBoss(Player player, boolean useCondensed) {
        if (useCondensed) {
            // One condensed resin covers one claim, the same deal the 20-resin domains offer.
            return player.getResinManager().useCondensedResin(1);
        }
        int cost = nextWeeklyBossResinCost(player);
        return player.getResinManager().useResin(cost);
    }

    /** Resin the next weekly-boss claim costs for this player: discounted for the first 3 a week. */
    public static int nextWeeklyBossResinCost(Player player) {
        return player.getWeeklyBossChestNum() < MAX_WEEKLY_BOSS_DISCOUNT_COUNT
                ? WEEKLY_BOSS_DISCOUNTED_RESIN_COST
                : WEEKLY_BOSS_RESIN_COST;
    }

    public void applyTrialTeam(Player player) {
        if (getDungeonData() == null || getDungeonData().getType() == null
                || emu.grasscutter.game.tps.TpsAvatarSystem.isTpsScene(scene.getSceneData())) return;
        DungeonTrialTeam trialTeam = null;

        switch (getDungeonData().getType()) {
                // case DUNGEON_PLOT is handled by quest execs
            case DUNGEON_ACTIVITY -> {
                if (getDungeonData().getPlayType() == null) return;
                switch (getDungeonData().getPlayType()) {
                    case DUNGEON_PLAY_TYPE_TRIAL_AVATAR -> {
                        val activityHandler =
                                player
                                        .getActivityManager()
                                        .getActivityHandlerAs(
                                                ActivityType.NEW_ACTIVITY_TRIAL_AVATAR, TrialAvatarActivityHandler.class);
                        trialTeam = activityHandler.map(TrialAvatarActivityHandler::getTrialAvatarDungeonTeam).orElse(null);
                    }
                }
            }
            case DUNGEON_ELEMENT_CHALLENGE -> {} // TODO
        }

        applyTrialTeam(player, trialTeam);
    }

    void applyTrialTeam(Player player, DungeonTrialTeam team) {
        // Dungeon exit already holds Scene. A separate DungeonManager monitor would invert
        // that order when adding/removing party entities calls back into Scene.
        synchronized (scene) {
            if (team == null || team.getTrialAvatarIds() == null || grantedTrialAvatars.containsKey(player)) return;
            var manager = player.getTeamManager();
            var ids = team.getTrialAvatarIds().stream().filter(Objects::nonNull).distinct()
                    .filter(id -> manager.getTrialAvatarGuid(id) == 0)
                    .filter(id -> {
                        var params = manager.getTrialAvatarParam(id);
                        return params.size() >= 2 && !manager.getTrialAvatars().containsKey(params.get(0));
                    }).toList();
            if (ids.isEmpty()) return;
            var introduced = new LinkedHashMap<Integer, Long>();
            try {
                manager.addTrialAvatars(ids);
            } finally {
                // A partial grant must also be cleaned on exit; existing quest grants are excluded.
                for (int id : ids) {
                    long guid = manager.getTrialAvatarGuid(id);
                    if (guid != 0) introduced.put(id, guid);
                }
                if (!introduced.isEmpty()) grantedTrialAvatars.put(player, introduced);
            }
        }
    }

    public void unsetTrialTeam(Player player) {
        synchronized (scene) {
            var introduced = grantedTrialAvatars.remove(player);
            if (introduced == null) return;
            var manager = player.getTeamManager();
            var ids = introduced.entrySet().stream()
                    .filter(entry -> manager.getTrialAvatarGuid(entry.getKey()) == entry.getValue())
                    .map(Map.Entry::getKey).toList();
            manager.removeTrialAvatar(ids);
        }
    }

    public void startDungeon() {
        scene.getDungeonBossCleanup().resetDungeon(this);
        this.startSceneTime = scene.getSceneTimeSeconds();
        scene.getPlayers()
                .forEach(
                        p -> {
                            p.getQuestManager()
                                    .queueEvent(
                                            QuestContent.QUEST_CONTENT_ENTER_DUNGEON,
                                            dungeonData.getId());
                            applyTrialTeam(p);
                        });
    }

    public void finishDungeon() {
        if (towerEndFinalized) return;
        if (isTowerDungeon()) {
            finishTowerDungeon();
            return;
        }
        this.notifyEndDungeon(true);
        finishDungeonResult();
    }

    private void finishDungeonResult() {
        this.endDungeon(BaseDungeonResult.DungeonEndReason.COMPLETED);

        // Call PlayerFinishDungeonEvent.
        new PlayerFinishDungeonEvent(this.getScene().getPlayers(), this.getScene(), this).call();

        // jump players to next dungeon if available
        if (this.dungeonData.getPassJumpDungeon() != 0) {
            for (var player : this.getScene().getPlayers()) {
                player.getServer()
                        .getDungeonSystem()
                        .enterDungeon(player, 0, this.dungeonData.getPassJumpDungeon(), false);
            }
        }
    }

    /** Capture identities before queueing; a retired chamber cannot settle its replacement. */
    public java.util.function.BooleanSupplier towerCompletionCurrent(
            WorldChallenge challenge, Player owner) {
        var current = captureTowerContext(challenge, owner);
        return () ->
                challenge != null
                        && challenge.isSuccess()
                        && !challenge.inProgress()
                        && !towerEndFinalized
                        && (pendingTowerEnd == null
                                || pendingTowerEnd == BaseDungeonResult.DungeonEndReason.COMPLETED)
                        && current.getAsBoolean();
    }

    private java.util.function.BooleanSupplier captureTowerContext(
            WorldChallenge challenge, Player owner) {
        var players = List.copyOf(scene.getPlayers());
        if (owner == null
                || players.size() != 1
                || players.get(0) != owner
                || challenge != null && challenge.getGroup() == null) return () -> false;
        var tower = owner.getTowerManager();
        int floor = tower.getCurrentFloorId();
        int level = tower.getCurrentLevelId();
        long startSerial = challenge == null ? 0 : challenge.getStartSerial();
        long lifecycle = towerLifecycle;
        var teams = tower.getTowerData().getAbyssAvatarIds();
        return () -> {
            var members = List.copyOf(scene.getPlayers());
            return isTowerDungeon()
                    && towerLifecycle == lifecycle
                    && scene.getDungeonManager() == this
                    && !scene.getScriptManager().isDestroyed()
                    && scene.getWorld().getScenes().get(scene.getId()) == scene
                    && scene.getChallenge() == challenge
                    && (challenge == null
                            || challenge.getStartSerial() == startSerial
                                    && challenge.getScene() == scene
                                    && scene.getScriptManager()
                                                    .getLoadedGroupById(challenge.getGroup().id)
                                            == challenge.getGroup())
                    && owner.getWorld() == scene.getWorld()
                    && owner.getScene() == scene
                    && members.size() == 1
                    && members.get(0) == owner
                    && tower.getCurrentFloorId() == floor
                    && tower.getCurrentLevelId() == level
                    && teams.equals(tower.getTowerData().getAbyssAvatarIds())
                    && teams.equals(owner.getTeamManager().getTemporaryTeamAvatarIds());
        };
    }

    private void finishTowerDungeon() {
        queueTowerEnd(BaseDungeonResult.DungeonEndReason.COMPLETED, null);
    }

    private void queueTowerEnd(BaseDungeonResult.DungeonEndReason reason, Runnable after) {
        var owner = scene.getPlayers().stream().findFirst().orElse(null);
        var challenge = scene.getChallenge();
        var before =
                reason.isSuccess()
                        ? towerCompletionCurrent(challenge, owner)
                        : captureTowerContext(challenge, owner);
        final java.util.function.BooleanSupplier current;
        final long generation;
        final boolean finalized;
        synchronized (scene) {
            if (!before.getAsBoolean()) return;
            if (after != null && !towerExitDispatched && towerAfterEnd == null)
                towerAfterEnd = after;
            finalized = towerEndFinalized;
            if (finalized) {
                current = before;
                generation = 0;
            } else {
                if (pendingTowerEnd != null && (reason.isSuccess() || !pendingTowerEnd.isSuccess()))
                    return;
                // Aborting also invalidates a challenge-success event that has not reached pass
                // conditions.
                if (!reason.isSuccess()) towerLifecycle++;
                pendingTowerEnd = reason;
                ended = true;
                generation = ++towerCompletionGeneration;
                current = captureTowerContext(challenge, owner);
                if (!reason.isSuccess() && challenge != null && challenge.inProgress())
                    challenge.fail();
            }
        }
        if (finalized) {
            runTowerExit(owner, current);
            return;
        }
        java.util.function.BooleanSupplier applicable =
                () ->
                        current.getAsBoolean()
                                && !towerEndFinalized
                                && pendingTowerEnd == reason
                                && towerCompletionGeneration == generation;
        try {
            scene.getScriptManager()
                    .callEvent(
                            new ScriptArgs(
                                    0, EventType.EVENT_DUNGEON_SETTLE, reason.isSuccess() ? 1 : 0),
                            applicable,
                            false,
                            () -> {
                                synchronized (owner.getSceneTransferLock()) {
                                    synchronized (scene) {
                                        if (!applicable.getAsBoolean()) return;
                                        // Consume the continuation; repeated finishDungeon calls
                                        // stay suppressed.
                                        towerCompletionGeneration++;
                                        towerEndFinalized = true;
                                        notifyEndPlayers(reason.isSuccess());
                                        if (reason.isSuccess()) finishDungeonResult();
                                        else endDungeon(reason);
                                        runTowerExit(owner, current);
                                    }
                                }
                            });
        } catch (java.util.concurrent.RejectedExecutionException error) {
            Grasscutter.getLogger().warn("Tower dungeon settle event was rejected", error);
        }
    }

    private void runTowerExit(Player owner, java.util.function.BooleanSupplier current) {
        synchronized (owner.getSceneTransferLock()) {
            synchronized (scene) {
                if (!current.getAsBoolean() || towerAfterEnd == null || towerExitDispatched) return;
                var exit = towerAfterEnd;
                towerAfterEnd = null;
                towerExitDispatched = true;
                exit.run();
            }
        }
    }

    boolean hasDispatchedTowerExit() {
        synchronized (scene) {
            return towerExitDispatched;
        }
    }

    public void quitDungeon() {
        quitDungeon(null);
    }

    /** A tower exit cleans the party and queues the teleport only after its Lua settlement. */
    public void quitDungeon(Runnable after) {
        if (isTowerDungeon() || towerEndFinalized) {
            queueTowerEnd(BaseDungeonResult.DungeonEndReason.QUIT, after);
            return;
        }
        this.notifyEndDungeon(false);
        this.endDungeon(BaseDungeonResult.DungeonEndReason.QUIT);
        if (after != null) after.run();
    }

    public void failDungeon() {
        if (towerEndFinalized) return;
        if (isTowerDungeon()) {
            queueTowerEnd(BaseDungeonResult.DungeonEndReason.FAILED, null);
            return;
        }
        this.notifyEndDungeon(false);
        this.endDungeon(BaseDungeonResult.DungeonEndReason.FAILED);
    }

    public void notifyEndDungeon(boolean successfully) {
        notifyEndPlayers(successfully);
        var future =
                scene.getScriptManager()
                        .callEvent(
                                new ScriptArgs(
                                        0, EventType.EVENT_DUNGEON_SETTLE, successfully ? 1 : 0));
        // Ordinary dungeon callers retain their existing synchronous notification contract.
        try {
            future.get();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private void notifyEndPlayers(boolean successfully) {
        scene.getPlayers()
                .forEach(
                        p -> {
                            // Trigger the fail and success event.
                            if (successfully) {
                                var dungeonId = this.getDungeonData().getId();
                                p.getPlayerProgress().markDungeonAsComplete(dungeonId);
                                if (!dungeonData.getType().isCountsToBattlepass()) {
                                    InvestigationHandbook.trigger(
                                            p, "TRIGGER_FINISH_DUNGEON", dungeonId, 1);
                                }
                            } else {
                                p.getQuestManager()
                                        .queueEvent(
                                                QuestContent.QUEST_CONTENT_FAIL_DUNGEON,
                                                dungeonData.getId());
                            }

                            // Battle pass trigger
                            if (dungeonData.getType().isCountsToBattlepass() && successfully) {
                                p.getBattlePassManager()
                                        .triggerMission(
                                                WatcherTriggerType.TRIGGER_FINISH_DUNGEON,
                                                dungeonData.getId(),
                                                1);
                            }
                        });
    }

    public void endDungeon(BaseDungeonResult.DungeonEndReason endReason) {
        scene.getDungeonBossCleanup().onSettle(this, endReason);
        if (scene.getDungeonSettleListeners() != null) {
            scene.getDungeonSettleListeners().forEach(o -> o.onDungeonSettle(this, endReason));
        }
        if (isTowerDungeon() && scene.getDungeonManager() == this)
            scene.getPlayers().stream()
                    .filter(
                            player ->
                                    player.getScene() == scene
                                            && !scene.getScriptManager().isDestroyed())
                    .forEach(player -> player.getTowerManager().onEnd());
        ended = true;
    }

    public void restartDungeon() {
        scene.getDungeonBossCleanup().resetDungeon(this);
        towerLifecycle++;
        towerCompletionGeneration++;
        pendingTowerEnd = null;
        towerEndFinalized = false;
        towerAfterEnd = null;
        towerExitDispatched = false;
        this.scene.setKilledMonsterCount(0);
        this.rewardedPlayers.clear();
        Arrays.fill(finishedConditions, 0);
        this.ended = false;
        this.activeDungeonWayPoints.clear();
    }

    public void cleanUpScene() {
        scene.getDungeonBossCleanup().resetDungeon(this);
        towerLifecycle++;
        towerCompletionGeneration++;
        pendingTowerEnd = null;
        towerEndFinalized = false;
        towerAfterEnd = null;
        towerExitDispatched = false;
        this.scene.setDungeonManager(null);
        this.scene.setKilledMonsterCount(0);
    }
}
