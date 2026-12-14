package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.entity.EntityRegion;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.*;

/** Exercise actual asynchronous Lua routing when multiple groups use the same region numbers. */
class QuestRegionRoutingTest {
    private AbilityTestFixture fixture;
    private SceneScriptManager manager;
    private Observer actor;
    private Observer bystander;
    private EntityAvatar avatar;

    private static class Observer extends AbilityTestFixture.TestPlayer {
        final List<Integer> entered = new ArrayList<>();
        final List<Integer> left = new ArrayList<>();

        @Override public void onEnterRegion(SceneRegion region) { entered.add(region.getGroupId()); }
        @Override public void onLeaveRegion(SceneRegion region) { left.add(region.getGroupId()); }
    }

    @BeforeEach
    void setup() throws Exception {
        fixture = new AbilityTestFixture();
        manager = fixture.scene.getScriptManager();
        actor = observer(10001);
        bystander = observer(10002);
        avatar = new EntityAvatar(fixture.scene, new Avatar() {
            @Override public Player getPlayer() { return actor; }
            @Override public void save() {}
        }) {
            @Override public void initAbilities() {}
        };
        fixture.scene.getEntities().put(avatar.getId(), avatar);
        actor.getTeamManager().getActiveTeam().add(avatar);
    }

    private Observer observer(int uid) {
        var player = new Observer();
        player.setUid(uid);
        player.setScene(fixture.scene);
        fixture.scene.getPlayers().add(player);
        return player;
    }

    @AfterEach
    void close() { fixture.close(); }

    private SceneGroup group(int id) {
        var group = SceneGroup.of(id);
        group.triggers = new HashMap<>();
        group.regions = new HashMap<>();
        return group;
    }

    private SceneTrigger trigger(SceneGroup group, int event, int config) {
        var trigger = new SceneTrigger();
        trigger.currentGroup = group;
        trigger.setEvent(event);
        trigger.setSource("");
        trigger.setName((event == EventType.EVENT_ENTER_REGION ? "ENTER_REGION_" : "LEAVE_REGION_") + config);
        group.triggers.put(trigger.getName(), trigger);
        return trigger;
    }

    private EntityRegion region(SceneGroup group, int config) {
        var meta = new SceneRegion();
        meta.group = group;
        meta.config_id = config;
        meta.pos = new Position(2, 3, 4);
        group.regions.put(config, meta);
        return new EntityRegion(fixture.scene, meta);
    }

    private void fire(EntityRegion region, int type, int target) throws Exception {
        manager.callEvent(new ScriptArgs(region.getGroupId(), type, region.getConfigId())
                .setSourceEntityId(region.getId()).setTargetEntityId(target)).get(5, TimeUnit.SECONDS);
    }

    @Test
    void oneRegionCannotConsumeAnotherGroupsTriggerOrAdvanceOtherPlayers() throws Exception {
        var a = group(133003901);
        var b = group(133003902);
        var first = region(a, 504);
        var second = region(b, 504);
        manager.registerRegion(first);
        manager.registerRegion(second);
        manager.registerTrigger(trigger(a, EventType.EVENT_ENTER_REGION, 504));
        manager.registerTrigger(trigger(b, EventType.EVENT_ENTER_REGION, 504));
        fire(second, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertEquals(List.of(b.id), actor.entered);
        assertTrue(bystander.entered.isEmpty());
        assertEquals(1, manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).size());
        fire(first, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertEquals(List.of(b.id, a.id), actor.entered);
        assertTrue(manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).isEmpty());
    }

    @Test
    void leavingOnlyNotifiesTheOwnerOfTheLiveAvatar() throws Exception {
        var group = group(133003901);
        var region = region(group, 505);
        manager.registerRegion(region);
        manager.registerTrigger(trigger(group, EventType.EVENT_LEAVE_REGION, 505));
        fire(region, EventType.EVENT_LEAVE_REGION, avatar.getId());
        assertEquals(List.of(group.id), actor.left);
        assertTrue(bystander.left.isEmpty());
    }

    @Test
    void nonAvatarMayRunALuaTriggerButCannotAdvancePlayerQuests() throws Exception {
        var group = group(133003901);
        var region = region(group, 505);
        manager.registerRegion(region);
        manager.registerTrigger(trigger(group, EventType.EVENT_ENTER_REGION, 505));
        fire(region, EventType.EVENT_ENTER_REGION, fixture.entity.getId());
        assertTrue(actor.entered.isEmpty());
        assertTrue(bystander.entered.isEmpty());
        assertTrue(manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).isEmpty());
    }

    @Test
    void aRemovedSourceCannotConsumeTheReplacementRegionTrigger() throws Exception {
        var group = group(133003901);
        var old = region(group, 504);
        manager.registerRegion(old);
        manager.deregisterRegion(old.getMetaRegion());
        var current = region(group, 504);
        manager.registerRegion(current);
        manager.registerTrigger(trigger(group, EventType.EVENT_ENTER_REGION, 504));
        fire(old, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertTrue(actor.entered.isEmpty());
        assertEquals(1, manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).size());
        fire(current, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertEquals(List.of(group.id), actor.entered);
    }

    @Test
    void removingAnIdenticalRegionInAnotherGroupCannotRemoveTheCurrentSource() {
        var first = region(group(133003901), 504);
        var second = region(group(133003902), 504);
        manager.registerRegion(first);
        manager.registerRegion(second);
        manager.deregisterRegion(second.getMetaRegion());
        assertSame(first, manager.getRegionById(first.getId()));
        assertNull(manager.getRegionById(second.getId()));
    }

    @Test
    void invocationLimitsBelongToTheGroupEvenWhenTriggerNamesMatch() throws Exception {
        var first = group(133003901);
        var second = group(133003902);
        var a = region(first, 504);
        var b = region(second, 504);
        manager.registerRegion(a);
        manager.registerRegion(b);
        for (var group : List.of(first, second)) {
            var trigger = trigger(group, EventType.EVENT_ENTER_REGION, 504);
            trigger.setTrigger_count(2);
            manager.registerTrigger(trigger);
        }
        assertNotEquals(first.triggers.get("ENTER_REGION_504"), second.triggers.get("ENTER_REGION_504"));
        fire(a, EventType.EVENT_ENTER_REGION, avatar.getId());
        fire(b, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertEquals(2, manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).size());
        fire(a, EventType.EVENT_ENTER_REGION, avatar.getId());
        assertEquals(1, manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).size());
        assertEquals(List.of(first.id, second.id, first.id), actor.entered);
    }

    @Test
    void repeatedRegistrationDoesNotLeaveASecondLiveRegionAfterUnload() {
        var group = group(133003901);
        var first = region(group, 504);
        var repeated = new EntityRegion(fixture.scene, first.getMetaRegion());
        manager.registerRegion(first);
        manager.registerRegion(repeated);
        manager.deregisterRegion(first.getMetaRegion());
        assertNull(manager.getRegionById(first.getId()));
        assertNull(manager.getRegionById(repeated.getId()));
    }

    @Test
    void bindingRegionFiveDoesNotAlsoRegisterFiftyOrFiveHundred() {
        var group = group(133003901);
        for (int id : List.of(5, 50, 504)) {
            region(group, id);
            trigger(group, EventType.EVENT_ENTER_REGION, id);
        }
        fixture.scene.loadTriggerFromGroup(group, "ENTER_REGION_5");
        assertEquals(List.of("ENTER_REGION_5"), manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION)
                .stream().map(SceneTrigger::getName).toList());
    }

    @Test
    void incompleteScriptOrMalformedNameCannotBreakPlayerLogin() {
        assertDoesNotThrow(() -> fixture.scene.loadTriggerFromGroup(SceneGroup.of(133003901), "ENTER_REGION_5"));
        var group = group(133003901);
        region(group, 5);
        assertDoesNotThrow(() -> fixture.scene.loadTriggerFromGroup(group, "ENTER_REGION_old"));
        assertDoesNotThrow(() -> fixture.scene.loadTriggerFromGroup(group, "old"));
        assertTrue(manager.getTriggersByEvent(EventType.EVENT_ENTER_REGION).isEmpty());
    }
}
