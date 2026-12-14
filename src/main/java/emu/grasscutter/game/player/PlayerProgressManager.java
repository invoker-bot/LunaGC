package emu.grasscutter.game.player;

import static emu.grasscutter.config.Configuration.GAME_OPTIONS;
import static emu.grasscutter.scripts.constants.EventType.EVENT_UNLOCK_TRANS_POINT;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.common.PointData;
import emu.grasscutter.data.excels.OpenStateData;
import emu.grasscutter.data.excels.OpenStateData.OpenStateCondType;
import emu.grasscutter.game.dailytask.DailyTaskManager;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.packet.send.*;
import java.util.*;
import java.util.stream.Collectors;

// @Entity
public final class PlayerProgressManager extends BasePlayerDataManager {
    /******************************************************************************************************************
     ******************************************************************************************************************
     * OPEN STATES
     ******************************************************************************************************************
     *****************************************************************************************************************/

    // Set of open states that are never unlocked, whether they fulfill the conditions or not.
    public static final Set<Integer> BLACKLIST_OPEN_STATES =
            Set.of(
                    48 // blacklist OPEN_STATE_LIMIT_REGION_GLOBAL to make Meledy happy. =D Remove this as
                    // soon as quest unlocks are fully implemented.
                    );

    public static final Set<Integer> IGNORED_OPEN_STATES =
            Set.of(
                    1404 // OPEN_STATE_MENGDE_INFUSEDCRYSTAL, causes quest 'Mine Craft' to be given to the
                    // player at the start of the game.
                    // This should be removed when city reputation is implemented.
                    );

    /** Compatibility view; defaults follow current resources rather than class loading time. */
    @Deprecated
    public static final Set<Integer> DEFAULT_OPEN_STATES =
            Collections.unmodifiableSet(
                    new AbstractSet<>() {
                        @Override
                        public Iterator<Integer> iterator() {
                            return currentDefaultOpenStates().iterator();
                        }

                        @Override
                        public int size() {
                            return currentDefaultOpenStates().size();
                        }

                        @Override
                        public boolean contains(Object value) {
                            return currentDefaultOpenStates().contains(value);
                        }
                    });

    private static Set<Integer> currentDefaultOpenStates() {
        return GameData.getOpenStateList().stream()
                .filter(PlayerProgressManager::isDefaultOpenState)
                .map(OpenStateData::getId)
                .collect(Collectors.toSet());
    }

    public static boolean isDefaultOpenState(OpenStateData state) {
        return !BLACKLIST_OPEN_STATES.contains(state.getId())
                && !IGNORED_OPEN_STATES.contains(state.getId())
                && ((state.isDefaultState() && !state.isAllowClientOpen()) || state.getId() == 1);
    }

    private static boolean isAutomaticOpenStateCandidate(OpenStateData state) {
        return !state.isAllowClientOpen()
                && (state.isDefaultState()
                        || (state.getCond() != null && !state.getCond().isEmpty()));
    }

    public PlayerProgressManager(Player player) {
        super(player);
    }

    /**********
     * Handler for player login.
     **********/
    public void onPlayerLogin() {
        // Try unlocking open states on player login. This handles accounts where unlock conditions
        // were
        // already met before certain open state unlocks were implemented.
        this.tryUnlockOpenStates(false);

        if (!GAME_OPTIONS.questing.enabled) {
            // Auto-unlock the first statue and map area.
            this.player.getUnlockedScenePoints(3).add(7);
            this.player.getUnlockedSceneAreas(3).add(1);
            // Allow the player to visit all areas.
            this.setOpenState(47, 1, false);
        }

        if (GAME_OPTIONS.unlockAllOpenStatesOnLogin) {
            for (var state : GameData.getOpenStateList()) {
                if (!BLACKLIST_OPEN_STATES.contains(state.getId())
                        && !IGNORED_OPEN_STATES.contains(state.getId())) {
                    this.setOpenState(state.getId(), 1, false);
                }
            }
        }

        // Publish the complete snapshot after optional sandbox unlocks.
        player.getSession().send(new PacketOpenStateUpdateNotify(this.player));
        this.addStatueQuestsOnLogin();
    }

    /**********
     * Direct getters and setters for open states.
     **********/
    public int getOpenState(int openState) {
        return this.player.getOpenStates().getOrDefault(openState, 0);
    }

    private void setOpenState(int openState, int value, boolean sendNotify) {
        int previousValue = this.player.getOpenStates().getOrDefault(openState, -1 /* non-existent */);

        if (value != previousValue) {
            this.player.getOpenStates().put(openState, value);

            this.player
                    .getQuestManager()
                    .queueEvent(QuestCond.QUEST_COND_OPEN_STATE_EQUAL, openState, value);

            if (sendNotify) {
                player.getSession().send(new PacketOpenStateChangeNotify(openState, value));
                InvestigationHandbook.onOpenStateChanged(player, openState);
            }
            if (BuildConfig.VERSION.equals("7.2.0")
                    && openState == DailyTaskManager.OPEN_STATE_DAILY_TASK
                    && value == 1 && player.getDailyTaskManager() != null) {
                player.getDailyTaskManager().ensureDailyTasksForToday();
            }
        }
    }

    private void setOpenState(int openState, int value) {
        this.setOpenState(openState, value, true);
    }

    /**********
     * Condition checking for setting open states.
     **********/
    private boolean areConditionsMet(OpenStateData openState) {
        // Check all conditions and test if at least one of them is violated.
        for (var condition : openState.getCond()) {
            var type = condition.getCondType();
            if (type == null) return false;
            switch (type) {
                case OPEN_STATE_COND_NONE -> {}
                    // For level conditions, check if the player has reached the necessary level.
                case OPEN_STATE_COND_PLAYER_LEVEL -> {
                    if (this.player.getLevel() < condition.getParam()) {
                        return false;
                    }
                }
                case OPEN_STATE_COND_QUEST -> {
                    // check sub quest id for quest finished met requirements
                    var quest = this.player.getQuestManager().getQuestById(condition.getParam());
                    if (quest == null || quest.getState() != QuestState.QUEST_STATE_FINISHED) {
                        return false;
                    }
                }
                case OPEN_STATE_COND_PARENT_QUEST -> {
                    // check main quest id for quest finished met requirements
                    // TODO not sure if its having or finished quest
                    var mainQuest =
                            this.player.getQuestManager().getMainQuestById(condition.getParam());
                    if (mainQuest == null
                            || mainQuest.getState()
                                    != ParentQuestState.PARENT_QUEST_STATE_FINISHED) {
                        return false;
                    }
                }
                    // ToDo: Implement.
                case OPEN_STATE_OFFERING_LEVEL, OPEN_STATE_CITY_REPUTATION_LEVEL -> {
                    return false;
                }
            }
        }

        // Done. If we didn't find any violations, all conditions are met.
        return true;
    }

    /**********
     * Setting open states from the client (via `SetOpenStateReq`).
     **********/
    public void setOpenStateFromClient(int openState, int value) {
        // Get the data for this open state.
        OpenStateData data = GameData.getOpenStateDataMap().get(openState);
        if (data == null) {
            this.player.sendPacket(new PacketSetOpenStateRsp(Retcode.RET_FAIL));
            return;
        }

        // Make sure that this is an open state that the client is allowed to set,
        // and that it doesn't have any further conditions attached.
        if (!data.isAllowClientOpen() || !this.areConditionsMet(data)) {
            this.player.sendPacket(new PacketSetOpenStateRsp(Retcode.RET_FAIL));
            return;
        }

        // Set.
        this.setOpenState(openState, value);
        this.player.sendPacket(new PacketSetOpenStateRsp(openState, value));
    }

    /** This force sets an open state, ignoring all conditions and permissions */
    public void forceSetOpenState(int openState, int value) {
        this.setOpenState(openState, value);
    }

    /**********
     * Triggered unlocking of open states (unlock states whose conditions have been met.)
     **********/
    public void tryUnlockOpenStates(boolean sendNotify) {
        // Get list of open states that are not yet unlocked.
        var lockedStates =
                GameData.getOpenStateList().stream()
                        .filter(s -> this.player.getOpenStates().getOrDefault(s.getId(), 0) == 0)
                        .toList();

        // Try unlocking all of them.
        for (var state : lockedStates) {
            // To auto-unlock a state, it has to meet three conditions:
            // * it can not be a state that is unlocked by the client,
            // * it has to meet all its unlock conditions, and
            // * it can not be in the blacklist.
            if (isAutomaticOpenStateCandidate(state)
                    && this.areConditionsMet(state)
                    && !BLACKLIST_OPEN_STATES.contains(state.getId())
                    && !IGNORED_OPEN_STATES.contains(state.getId())) {
                this.setOpenState(state.getId(), 1, sendNotify);
            }
        }
    }

    public void tryUnlockOpenStates() {
        this.tryUnlockOpenStates(true);
    }

    /******************************************************************************************************************
     ******************************************************************************************************************
     * MAP AREAS AND POINTS
     ******************************************************************************************************************
     *****************************************************************************************************************/
    private void addStatueQuestsOnLogin() {
        // Get all currently existing subquests for the "unlock all statues" main quest.
        var statueMainQuest = GameData.getMainQuestDataMap().get(303);
        if (statueMainQuest == null) return;
        var statueSubQuests = statueMainQuest.getSubQuests();

        // Add the main statue quest if it isn't active yet.
        var statueGameMainQuest = this.player.getQuestManager().getMainQuestById(303);
        if (statueGameMainQuest == null) {
            this.player.getQuestManager().addQuest(30302);
            statueGameMainQuest = this.player.getQuestManager().getMainQuestById(303);
        }
        if (statueGameMainQuest == null) return;

        // Set all subquests to active if they aren't already finished.
        for (var subData : statueSubQuests) {
            var subGameQuest = statueGameMainQuest.getChildQuestById(subData.getSubId());
            if (subGameQuest != null && subGameQuest.getState() == QuestState.QUEST_STATE_UNSTARTED) {
                this.player.getQuestManager().addQuest(subData.getSubId());
            }
        }
    }

    public boolean lockTransPoint(int sceneId, int pointId) {
        if (!knownTransPoint(sceneId, pointId)) return false;
        synchronized (player) {
            if (player.getForceLockedScenePoints(sceneId).add(pointId)) player.save();
            player.sendPacket(PacketScenePointUnlockNotify.lock(sceneId, pointId));
        }
        return true;
    }

    private static boolean knownTransPoint(int sceneId, int pointId) {
        if (sceneId <= 0 || pointId <= 0) return false;
        var entry = GameData.getScenePointEntryById(sceneId, pointId);
        return entry != null
                && entry.getSceneId() == sceneId
                && entry.getPointData() != null
                && entry.getPointData().getId() == pointId;
    }

    /** Retained for plugins; resource metadata determines the reward instead of the caller hint. */
    @Deprecated
    public boolean unlockTransPoint(int sceneId, int pointId, boolean isStatue) {
        return unlockTransPoint(sceneId, pointId);
    }

    public boolean unlockTransPoint(int sceneId, int pointId) {
        return applyPointUnlock(sceneId, pointId, false) == PointUnlock.CHANGED;
    }

    private enum PointUnlock { REJECTED, UNCHANGED, CHANGED }

    /** Client retries receive a reply, but only server quest actions may lift a lock. */
    public Retcode activateTransPoint(int sceneId, int pointId) {
        return applyPointUnlock(sceneId, pointId, true) == PointUnlock.REJECTED
                ? Retcode.RET_POINT_NOT_UNLOCKED : Retcode.RET_SUCC;
    }

    // Allow some slack for batched movement updates at a waypoint.
    private static final double CLIENT_POINT_RANGE = 15.0;

    private boolean canActivatePoint(int sceneId, PointData point) {
        if (player.isScenePointForceLocked(sceneId, point.getId())) return false;
        if (!BuildConfig.VERSION.equals("7.2.0")) return true;
        if (sceneId != player.getSceneId() || point.isStatue() || point.isForbidSimpleUnlock()
                || point.isGroupLimit()) return false;
        if (!"TransPointNormal".equals(point.getType()) && !"DungeonEntry".equals(point.getType()))
            return false;
        return point.getPos() != null && player.getPosition() != null
                && player.getPosition().computeDistance(point.getPos()) <= CLIENT_POINT_RANGE;
    }

    private PointUnlock applyPointUnlock(int sceneId, int pointId, boolean fromClient) {
        if (!knownTransPoint(sceneId, pointId)) return PointUnlock.REJECTED;
        var point = GameData.getScenePointEntryById(sceneId, pointId).getPointData();
        boolean isStatue = point.isStatue();
        final boolean newlyDiscovered, releasedLock;
        synchronized (player) {
            if (fromClient && !canActivatePoint(sceneId, point)) return PointUnlock.REJECTED;
            releasedLock = !fromClient && player.getForceLockedScenePoints(sceneId).remove(pointId);
            newlyDiscovered = player.getUnlockedScenePoints(sceneId).add(pointId);
            if (!newlyDiscovered && !releasedLock) return PointUnlock.UNCHANGED;
            player.save();
            player.sendPacket(
                    releasedLock
                            ? PacketScenePointUnlockNotify.releaseQuestLock(sceneId, pointId)
                            : new PacketScenePointUnlockNotify(sceneId, pointId));
        }

        // Give primogems  and Adventure EXP for unlocking.
        if (newlyDiscovered) {
            this.player.getInventory().addItem(201, 5, ActionReason.UnlockPointReward);
            this.player
                    .getInventory()
                    .addItem(102, isStatue ? 50 : 10, ActionReason.UnlockPointReward);
        }

        // this.player.sendPacket(new
        // PacketPlayerPropChangeReasonNotify(this.player.getProperty(PlayerProperty.PROP_PLAYER_EXP),
        // PlayerProperty.PROP_PLAYER_EXP, PropChangeReason.PROP_CHANGE_REASON_PLAYER_ADD_EXP));

        // Fire quest trigger for trans point unlock.
        this.player
                .getQuestManager()
                .queueEvent(QuestContent.QUEST_CONTENT_UNLOCK_TRANS_POINT, sceneId, pointId);
        var scene = player.getScene();
        if (scene != null)
            scene.getScriptManager()
                    .callEvent(new ScriptArgs(0, EVENT_UNLOCK_TRANS_POINT, sceneId, pointId));

        InvestigationHandbook.refreshAndNotify(player);

        return PointUnlock.CHANGED;
    }

    public void unlockSceneArea(int sceneId, int areaId) {
        // Add the area to the list of unlocked areas in its scene.
        this.player.getUnlockedSceneAreas(sceneId).add(areaId);

        // Send packet.
        this.player.sendPacket(new PacketSceneAreaUnlockNotify(sceneId, areaId));
        InvestigationHandbook.refreshAndNotify(player);
    }

    /** Give replace costume to player (Amber, Jean, Mona, Rosaria) */
    public void addReplaceCostumes() {
        var currentPlayerCostumes = player.getCostumeList();
        GameData.getAvatarReplaceCostumeDataMap()
                .keySet()
                .forEach(
                        costumeId -> {
                            if (GameData.getAvatarCostumeDataMap().get(costumeId) == null
                                    || currentPlayerCostumes.contains(costumeId)) {
                                return;
                            }
                            this.player.addCostume(costumeId);
                        });
    }

    /** Quest progress */
    public void addQuestProgress(int id, int count) {
        var newCount = player.getPlayerProgress().addToCurrentProgress(String.valueOf(id), count);
        player.save();
        player
                .getQuestManager()
                .queueEvent(QuestContent.QUEST_CONTENT_ADD_QUEST_PROGRESS, id, newCount);
    }

    /** Item history */
    public void addItemObtainedHistory(int id, int count) {
        var newCount = player.getPlayerProgress().addToItemHistory(id, count);
        player.save();
        player.getQuestManager().queueEvent(QuestCond.QUEST_COND_HISTORY_GOT_ANY_ITEM, id, newCount);
    }

    /******************************************************************************************************************
     ******************************************************************************************************************
     * SCENETAGS
     ******************************************************************************************************************
     *****************************************************************************************************************/
    public void addSceneTag(int sceneId, int sceneTagId) {
        player.getSceneTags().computeIfAbsent(sceneId, k -> new HashSet<>()).add(sceneTagId);
        player.sendPacket(new PacketPlayerWorldSceneInfoListNotify(player));
    }

    public void delSceneTag(int sceneId, int sceneTagId) {
        // Sanity check
        if (player.getSceneTags().get(sceneId) == null) {
            // Can't delete something that doesn't exist
            return;
        }
        player.getSceneTags().get(sceneId).remove(sceneTagId);
        player.sendPacket(new PacketPlayerWorldSceneInfoListNotify(player));
    }

    public boolean checkSceneTag(int sceneId, int sceneTagId) {
        return player.getSceneTags().get(sceneId).contains(sceneTagId);
    }
}
