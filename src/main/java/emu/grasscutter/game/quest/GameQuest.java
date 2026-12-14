package emu.grasscutter.game.quest;

import dev.morphia.annotations.*;
import emu.grasscutter.*;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.data.excels.quest.QuestData;
import emu.grasscutter.game.dungeons.enums.DungeonPassConditionType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.WatcherTriggerType;
import emu.grasscutter.game.quest.enums.*;
import emu.grasscutter.net.proto.ChapterStateOuterClass;
import emu.grasscutter.net.proto.QuestOuterClass.Quest;
import emu.grasscutter.scripts.data.SceneGroup;
import emu.grasscutter.server.event.player.PlayerCompleteQuestEvent;
import emu.grasscutter.server.packet.send.*;
import emu.grasscutter.utils.Utils;
import it.unimi.dsi.fastutil.ints.IntIntImmutablePair;
import java.util.*;
import javax.script.Bindings;
import lombok.*;

@Entity
public class GameQuest {
    @Transient @Getter @Setter private GameMainQuest mainQuest;
    @Transient @Getter private QuestData questData;

    @Getter private int subQuestId;
    @Getter private int mainQuestId;
    @Getter public volatile QuestState state;
    @Transient @Getter private transient volatile long executionRevision;

    @Getter @Setter private int startTime;
    @Getter @Setter private int acceptTime;
    @Getter @Setter private int finishTime;

    @Getter @Setter private long startGameDay;

    @Getter private int[] finishProgressList;
    @Getter private int[] failProgressList;
    @Getter private List<String> finishConditionKeys;
    @Getter private List<String> failConditionKeys;
    @Getter private List<QuestProgressBinding.RetiredProgress> retiredFinishProgress;
    @Getter private List<QuestProgressBinding.RetiredProgress> retiredFailProgress;
    @Getter private int[] legacyFinishProgressList;
    @Getter private int[] legacyFailProgressList;
    @Transient @Getter private Map<String, TriggerExcelConfigData> triggerData;
    @Getter private Map<String, Boolean> triggers;
    private transient Bindings bindings;

    @Deprecated // Morphia only. Do not use.
    public GameQuest() {}

    public GameQuest(GameMainQuest mainQuest, QuestData questData) {
        this.mainQuest = mainQuest;
        this.subQuestId = questData.getId();
        this.mainQuestId = questData.getMainId();
        this.questData = questData;
        this.state = QuestState.QUEST_STATE_UNSTARTED;
        this.triggerData = new HashMap<>();
        this.triggers = new HashMap<>();
        resetContentProgress();
        this.finishTime = 0;
    }

    /** A new phase invalidates delayed actions even when state and timestamps repeat. */
    public synchronized void setState(QuestState state) {
        this.state = state;
        executionRevision++;
    }

    public void start() {
        this.acceptTime = Utils.getCurrentSeconds();
        this.startTime = this.acceptTime;
        this.startGameDay = getOwner().getWorld().getTotalGameTimeDays();
        setState(QuestState.QUEST_STATE_UNFINISHED);

        triggers.clear();
        restoreRegionTriggers();

        this.getOwner().sendPacket(new PacketQuestListUpdateNotify(this));

        if (ChapterData.getBeginQuestChapterMap().containsKey(subQuestId)) {
            this.getOwner()
                    .sendPacket(
                            new PacketChapterStateNotify(
                                    ChapterData.getBeginQuestChapterMap().get(subQuestId).getId(),
                                    ChapterStateOuterClass.ChapterState.CHAPTER_STATE_BEGIN));
        }

        // Some subQuests and talks become active when some other subQuests are unfinished (even from
        // different MainQuests)
        this.triggerStateEvents();

        this.getQuestData()
                .getBeginExec()
                .forEach(e -> getOwner().getServer().getQuestSystem().triggerExec(this, e, e.getParam()));
        this.getOwner().getQuestManager().checkQuestAlreadyFulfilled(this);

        if (DebugConstants.LOG_QUEST_START) {
            Grasscutter.getLogger().debug("Quest {} is started", subQuestId);
        }

        this.save();
    }

    /**
     * Triggers events: 'QUEST_COND_STATE_EQUAL', 'QUEST_COND_STATE_NOT_EQUAL',
     * 'QUEST_CONTENT_QUEST_STATE_EQUAL', 'QUEST_CONTENT_QUEST_STATE_NOT_EQUAL'
     */
    public void triggerStateEvents() {
        var questManager = this.getOwner().getQuestManager();
        var questId = this.getSubQuestId();
        var state = this.getState().getValue();

        questManager.queueEvent(QuestCond.QUEST_COND_STATE_EQUAL, questId, state, 0, 0, 0);
        questManager.queueEvent(QuestCond.QUEST_COND_STATE_NOT_EQUAL, questId, state, 0, 0, 0);
        questManager.queueEvent(QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL, questId, state, 0, 0, 0);
        questManager.queueEvent(
                QuestContent.QUEST_CONTENT_QUEST_STATE_NOT_EQUAL, questId, state, 0, 0, 0);
        var activities = this.getOwner().getActivityManager();
        if (activities != null) activities.onQuestStateChanged(questId);
    }

    /** Restore runtime bindings without re-accepting a saved quest or resetting its fired bits. */
    void restoreRegionTriggers() {
        if (questData == null || state != QuestState.QUEST_STATE_UNFINISHED) return;
        triggerData = new HashMap<>();
        bindRegionTriggers(questData.getFinishCond());
        bindRegionTriggers(questData.getFailCond());
    }

    private void bindRegionTriggers(List<QuestData.QuestContentCondition> conditions) {
        if (conditions == null) return;
        for (var condition : conditions) {
            if (condition.getType() != QuestContent.QUEST_CONTENT_TRIGGER_FIRE
                    || condition.getParam() == null || condition.getParam().length == 0) continue;
            var trigger = GameData.getTriggerExcelConfigDataMap().get(condition.getParam()[0]);
            if (trigger == null || trigger.getTriggerName() == null) continue;
            String name = trigger.getTriggerName();
            if (triggerData.putIfAbsent(name, trigger) != null) continue;
            triggers.putIfAbsent(name, false);
            if (Boolean.TRUE.equals(triggers.get(name))) continue;

            var world = getOwner().getWorld();
            var scene = world == null ? null : world.getSceneById(trigger.getSceneId());
            if (scene == null) continue;
            var group = scene.getScriptManager().getLoadedGroupById(trigger.getGroupId());
            if (group == null) {
                group = SceneGroup.of(trigger.getGroupId()).load(trigger.getSceneId());
            }
            scene.loadTriggerFromGroup(group, name);
        }
    }

    public String getTriggerNameById(int id) {
        TriggerExcelConfigData trigger = GameData.getTriggerExcelConfigDataMap().get(id);
        if (trigger != null) {
            String triggerName = trigger.getTriggerName();
            return triggerName;
        }
        // return empty string if can't find trigger
        return "";
    }

    public Player getOwner() {
        return this.getMainQuest().getOwner();
    }

    public void setConfig(QuestData config) {
        rebindConfig(config);
    }

    /**
     * Returns whether persisted progress metadata changed; binding itself has no gameplay effects.
     */
    public boolean rebindConfig(QuestData config) {
        if (config == null
                || getSubQuestId() != config.getId()
                || getMainQuestId() != config.getMainId()) return false;
        var oldFinishKeys = finishConditionKeys;
        var oldFailKeys = failConditionKeys;
        // A live resource reload still has the previous definition, even before key metadata
        // exists.
        if (questData != null) {
            if (oldFinishKeys == null)
                oldFinishKeys = QuestProgressBinding.keys(questData.getFinishCond());
            if (oldFailKeys == null)
                oldFailKeys = QuestProgressBinding.keys(questData.getFailCond());
        }
        var finish =
                QuestProgressBinding.bind(
                        finishProgressList,
                        oldFinishKeys,
                        QuestProgressBinding.keys(config.getFinishCond()),
                        retiredFinishProgress,
                        legacyFinishProgressList);
        var fail =
                QuestProgressBinding.bind(
                        failProgressList,
                        oldFailKeys,
                        QuestProgressBinding.keys(config.getFailCond()),
                        retiredFailProgress,
                        legacyFailProgressList);
        boolean changed =
                finish.changed()
                        || fail.changed()
                        || !Objects.equals(finishConditionKeys, finish.keys())
                        || !Objects.equals(failConditionKeys, fail.keys());
        this.questData = config;
        if (triggers == null) triggers = new HashMap<>();
        finishProgressList = finish.progress();
        finishConditionKeys = finish.keys();
        retiredFinishProgress = finish.retired();
        legacyFinishProgressList = finish.legacy();
        failProgressList = fail.progress();
        failConditionKeys = fail.keys();
        retiredFailProgress = fail.retired();
        legacyFailProgressList = fail.legacy();
        return changed;
    }

    private void resetContentProgress() {
        finishConditionKeys = QuestProgressBinding.keys(questData.getFinishCond());
        failConditionKeys = QuestProgressBinding.keys(questData.getFailCond());
        finishProgressList = new int[finishConditionKeys.size()];
        failProgressList = new int[failConditionKeys.size()];
        retiredFinishProgress = null;
        retiredFailProgress = null;
        legacyFinishProgressList = null;
        legacyFailProgressList = null;
    }

    public void setFinishProgress(int index, int value) {
        this.finishProgressList[index] = value;
    }

    public void setFailProgress(int index, int value) {
        failProgressList[index] = value;
    }

    public boolean clearProgress(boolean notifyDelete) {
        // TODO improve
        var oldState = state;
        if (questData.getAcceptCond() != null && questData.getAcceptCond().size() != 0) {
            this.getMainQuest()
                    .getQuestManager()
                    .getAcceptProgressLists()
                    .put(this.getSubQuestId(), new int[questData.getAcceptCond().size()]);
        }

        if (questData.getFinishCond() != null && questData.getFinishCond().size() != 0) {
            for (var condition : questData.getFinishCond()) {
                if (condition.getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY) {
                    this.getOwner().getPlayerProgress().resetCurrentProgress(condition.getParamStr());
                }
            }
        }

        if (questData.getFailCond() != null && questData.getFailCond().size() != 0) {
            for (var condition : questData.getFailCond()) {
                if (condition.getType() == QuestContent.QUEST_CONTENT_LUA_NOTIFY) {
                    this.getOwner().getPlayerProgress().resetCurrentProgress(condition.getParamStr());
                }
            }
        }

        resetContentProgress();

        this.getMainQuest().getTalks().values().removeIf(talk -> talk.getId() == this.getSubQuestId());

        this.getOwner().getPlayerProgress().resetCurrentProgress(String.valueOf(this.subQuestId));

        setState(QuestState.QUEST_STATE_UNSTARTED);
        finishTime = 0;
        acceptTime = 0;
        startTime = 0;

        if (oldState == QuestState.QUEST_STATE_UNSTARTED) {
            return false;
        }
        if (notifyDelete) {
            getOwner().sendPacket(new PacketDelQuestNotify(getSubQuestId()));
        }
        save();
        return true;
    }

    public void finish() {
        // Call PlayerCompleteQuestEvent.
        var event = new PlayerCompleteQuestEvent(this.getOwner(), this);
        if (!event.call()) return;

        // Check if the quest has been finished.
        synchronized (this) {
            if (this.state == QuestState.QUEST_STATE_FINISHED) {
                Grasscutter.getLogger().debug("Quest {} was already finished.", this.getSubQuestId());
                return;
            }

            setState(QuestState.QUEST_STATE_FINISHED);
        }
        this.finishTime = Utils.getCurrentSeconds();

        this.getOwner().sendPacket(new PacketQuestListUpdateNotify(this));

        if (this.getQuestData().isFinishParent()) {
            // This quest finishes the questline - the main quest will also save the quest to db, so we
            // don't have to call save() here
            this.getMainQuest().finish();
        }
        WorldWatchers.questFinished(getOwner(), getSubQuestId(), false);

        this.getQuestData()
                .getFinishExec()
                .forEach(e -> getOwner().getServer().getQuestSystem().triggerExec(this, e, e.getParam()));
        // Some subQuests have conditions that subQuests are finished (even from different MainQuests)
        this.getOwner()
                .getQuestManager()
                .queueEvent(
                        QuestContent.QUEST_CONTENT_QUEST_STATE_EQUAL,
                        this.subQuestId,
                        this.state.getValue(),
                        0,
                        0,
                        0);
        this.getOwner()
                .getQuestManager()
                .queueEvent(QuestContent.QUEST_CONTENT_FINISH_PLOT, this.subQuestId, 0);
        this.triggerStateEvents();
        this.getOwner()
                .getActivityManager()
                .triggerWatcher(
                        WatcherTriggerType.TRIGGER_FINISH_QUEST_AND, String.valueOf(this.subQuestId));
        this.getOwner()
                .getScene()
                .triggerDungeonEvent(DungeonPassConditionType.DUNGEON_COND_FINISH_QUEST, getSubQuestId());

        this.getOwner().getProgressManager().tryUnlockOpenStates();

        if (ChapterData.getEndQuestChapterMap().containsKey(subQuestId)) {
            this.getMainQuest()
                    .getOwner()
                    .sendPacket(
                            new PacketChapterStateNotify(
                                    ChapterData.getEndQuestChapterMap().get(subQuestId).getId(),
                                    ChapterStateOuterClass.ChapterState.CHAPTER_STATE_END));
        }

        // Give items for completing the quest.
        this.getQuestData()
                .getGainItems()
                .forEach(item -> this.getOwner().getInventory().addItem(item, ActionReason.QuestItem));

        this.save();
        Grasscutter.getLogger().debug("Quest {} was completed.", subQuestId);
    }

    // TODO
    public void fail() {
        setState(QuestState.QUEST_STATE_FAILED);
        this.finishTime = Utils.getCurrentSeconds();

        this.getOwner().sendPacket(new PacketQuestListUpdateNotify(this));

        // Some subQuests have conditions that subQuests fail (even from different MainQuests)
        this.triggerStateEvents();

        this.getQuestData()
                .getFailExec()
                .forEach(e -> getOwner().getServer().getQuestSystem().triggerExec(this, e, e.getParam()));

        if (this.getQuestData().getTrialAvatarList() != null) {
            this.getQuestData()
                    .getTrialAvatarList()
                    .forEach(t -> this.getOwner().getTeamManager().removeTrialAvatar(t));
        }

        Grasscutter.getLogger().debug("Quest {} is failed", subQuestId);
    }

    // Return true if it did the rewind
    public boolean rewind(boolean notifyDelete) {
        getMainQuest().getChildQuests().values().stream()
                .filter(p -> p.getQuestData().getOrder() > this.getQuestData().getOrder())
                .forEach(
                        q -> {
                            q.clearProgress(notifyDelete);
                        });
        clearProgress(notifyDelete);
        this.start();
        return true;
    }

    /**
     * @return A list of dungeon IDs associated with the quest's 'QUEST_CONTENT_ENTER_DUNGEON'
     *     triggers. The first element of the pair is the dungeon ID. The second element of the pair
     *     is the dungeon's scene point.
     */
    public List<IntIntImmutablePair> getDungeonIds() {
        // Check if this quest is active.
        if (this.state != QuestState.QUEST_STATE_UNFINISHED) return List.of();

        return this.getQuestData().getFinishCond().stream()
                .filter(cond -> cond.getType() == QuestContent.QUEST_CONTENT_ENTER_DUNGEON)
                .map(
                        condition -> {
                            var params = condition.getParam();
                            // The first parameter is the ID of the dungeon.
                            // The second parameter is the dungeon entry's scene point.
                            // ex. [1, 1] = dungeon ID 1, scene point 1 or 'KaeyaDungeon'.
                            return new IntIntImmutablePair(params[0], params[1]);
                        })
                .toList();
    }

    public void save() {
        getMainQuest().save();
    }

    public Quest toProto() {
        Quest.Builder proto =
                Quest.newBuilder()
                        .setQuestId(getSubQuestId())
                        .setState(getState().getValue())
                        .setParentQuestId(getMainQuestId())
                        .setStartTime(getStartTime())
                        .setStartGameTime(438)
                        .setAcceptTime(getAcceptTime());

        if (getFinishProgressList() != null) {
            for (int i : getFinishProgressList()) {
                proto.addFinishProgressList(i);
            }
        }

        if (getFailProgressList() != null) {
            for (int i : getFailProgressList()) {
                proto.addFailProgressList(i);
            }
        }

        return proto.build();
    }

    @Override
    public String toString() {
        return "Main Quest: %s; Sub Quest: %s; State: %s"
                .formatted(this.getMainQuestId(), this.getSubQuestId(), this.getState());
    }
}
