package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.data.*;
import java.util.*;
import javax.script.Bindings;
import org.junit.jupiter.api.*;

class SceneBlockSelectionTest extends QuestTestFixture {
    private final Map<Integer, SceneBlock> blocks = new LinkedHashMap<>();
    private final Set<Integer> visible = new HashSet<>();
    private final List<SceneGroup> selected = new ArrayList<>();
    private Scene scene;
    private SceneScriptManager scripts;

    @BeforeEach
    void prepareScene() throws Exception {
        // The fixture supplies block metadata. A real asynchronous script load could replace it.
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = false;
        scene = new Scene(player.getWorld(), gson.fromJson("{id:3,type:'SCENE_WORLD'}", SceneData.class)) {
            @Override public Set<Integer> getPlayerActiveGroups(Player ignored) { return visible; }
            @Override public void onLoadGroup(List<SceneGroup> groups) { selected.addAll(groups); }
            @Override public void onRegisterGroups() {}
        };
        scene.getPlayers().add(player);
        scripts = scene.getScriptManager();
        var meta = new SceneMeta();
        meta.blocks = blocks;
        replaceField(SceneScriptManager.class, scripts, "meta", meta);
    }

    private SceneGroup register(int blockId, int groupId) {
        var block = blocks.computeIfAbsent(blockId, id -> {
            var value = new SceneBlock();
            value.id = id;
            value.groups = new LinkedHashMap<>();
            value.setLoaded(true);
            return value;
        });
        var group = SceneGroup.of(groupId);
        group.block_id = blockId;
        block.groups.put(groupId, group);
        return group;
    }

    @Test
    void streamingOnlyReadsTheMatchingBlockAndSkipsDynamicGroups() {
        register(3001, 133001001);
        var beach = register(3003, 133003001);
        var event = register(3003, 133003901);
        event.dynamic_load = true;
        visible.addAll(List.of(beach.id, event.id));
        scene.checkGroups();
        assertEquals(List.of(beach), selected);
        assertEquals(Set.of(blocks.get(3003)), scene.getLoadedBlocks());
        assertSame(event, scripts.findGroupById(event.id));
    }

    @Test
    void directLookupsStillPreferLocalOverridesAndDoNotInstantiateGroups() {
        register(3001, 133001001);
        var beach = register(3003, 133003001);
        var override = SceneGroup.of(beach.id);
        scripts.registerLocalGroups(List.of(override));
        assertSame(override, scripts.findGroupById(beach.id));
        assertTrue(scene.getLoadedBlocks().isEmpty());
        scripts.unregisterLocalGroups(List.of(beach.id));
        assertSame(beach, scripts.findGroupById(beach.id));
        assertTrue(scene.getLoadedGroups().isEmpty());
        assertTrue(selected.isEmpty());
        assertEquals(Set.of(blocks.get(3003)), scene.getLoadedBlocks());
    }

    @Test
    void aWrongNumericHintFallsBackToAnActualBlockEntry() {
        register(1061, 131061001);
        var exception = register(3106, 131061694);
        assertSame(exception, scripts.findGroupById(exception.id));
        visible.add(exception.id);
        scene.checkGroups();
        assertEquals(List.of(exception), selected);
        assertNull(scripts.findGroupById(131061999));
    }

    @Test
    void aMissingScriptIsNotPublishedAndCanBeRetried() {
        var missing = new SceneBlock() {
            @Override public SceneBlock load(int sceneId, Bindings context) { return null; }
        };
        missing.id = 3001;
        blocks.put(3001, missing);
        assertFalse(scene.loadBlock(missing));
        assertFalse(scene.getLoadedBlocks().contains(missing));
        assertFalse(scripts.getLoadedGroupSetPerBlock().containsKey(3001));
        var actual = register(3106, 133001014);
        visible.add(actual.id);
        scene.checkGroups();
        assertEquals(List.of(actual), selected);
        blocks.remove(3001);
        var recovered = register(3001, 133001001);
        assertSame(recovered, scripts.findGroupById(recovered.id));
    }
}
