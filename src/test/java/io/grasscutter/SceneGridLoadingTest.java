package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.scene.SceneData;
import emu.grasscutter.game.entity.EntityRegion;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.game.world.Scene;
import emu.grasscutter.scripts.SceneScriptManager;
import emu.grasscutter.scripts.data.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import javax.script.Bindings;
import org.junit.jupiter.api.Test;

class SceneGridLoadingTest extends QuestTestFixture {
    private final AtomicInteger unloaded = new AtomicInteger();

    private Scene isolated(SceneBlock block) throws Exception {
        Grasscutter.getConfig().server.game.enableScriptInBigWorld = false;
        var scene = new Scene(player.getWorld(), gson.fromJson("{id:3,type:'SCENE_WORLD'}", SceneData.class)) {
            @Override public void unloadGroup(SceneBlock ignored, int id) { unloaded.incrementAndGet(); }
        };
        player.setScene(scene);
        scene.getPlayers().add(player);
        var meta = new SceneMeta();
        block.id = 3003;
        block.groups = Map.of();
        meta.blocks = Map.of(block.id, block);
        var scripts = scene.getScriptManager();
        replaceField(SceneScriptManager.class, scripts, "noCacheGroupGridsToDisk", true);
        replaceField(SceneScriptManager.class, scripts, "meta", meta);
        replaceField(SceneScriptManager.class, scripts, "isInit", true);
        return scene;
    }

    @Test
    void aSceneWithoutScriptsFinishesAfterItsFallbackPass() throws Exception {
        var scene = isolated(new SceneBlock());
        replaceField(SceneScriptManager.class, scene.getScriptManager(), "isInit", false);
        var callbacks = new AtomicInteger();
        scene.runWhenFinished(callbacks::incrementAndGet);
        scene.onTick();
        assertTrue(scene.isFinishedLoading());
        assertEquals(1, callbacks.get());
    }

    @Test
    void scriptInitializationBetweenStreamChecksCannotFinishTheSceneEarly() throws Exception {
        var scene = isolated(new SceneBlock() {
            @Override public SceneBlock load(int id, Bindings context) { return this; }
        });
        var scripts = scene.getScriptManager();
        var callbacks = new AtomicInteger();
        scene.runWhenFinished(callbacks::incrementAndGet);
        replaceField(SceneScriptManager.class, scripts, "isInit", false);
        replaceField(SceneScriptManager.class, scripts, "initAttempted", false);
        scene.onTick();
        assertFalse(scene.isFinishedLoading());
        replaceField(SceneScriptManager.class, scripts, "isInit", true);
        replaceField(SceneScriptManager.class, scripts, "initAttempted", true);
        // The script finished, but the next streaming pass has not run.
        replaceField(Scene.class, scene, "lastStreamCheck", System.currentTimeMillis());
        scene.onTick();
        assertFalse(scene.isFinishedLoading());
        assertEquals(0, callbacks.get());
        assertEquals(6, scripts.getGroupGrids().size());
        replaceField(Scene.class, scene, "lastStreamCheck", 0L);
        scene.onTick();
        assertTrue(scene.isFinishedLoading());
        assertEquals(1, callbacks.get());
    }

    @Test
    void anUnplacedRegionCannotDiscardTheWholeSceneOrCreateAnOriginTrigger() throws Exception {
        var group = SceneGroup.of(133003901);
        group.setLoaded(true);
        group.pos = new Position(2680, 197, -1640);
        group.monsters = Map.of();
        group.gadgets = Map.of();
        group.npcs = Map.of();
        var missing = new SceneRegion();
        missing.group = group;
        missing.config_id = 504;
        var valid = new SceneRegion();
        valid.group = group;
        valid.config_id = 505;
        valid.pos = new Position(100, 10, 200);
        group.regions = Map.of(504, missing, 505, valid);
        var scene = isolated(new SceneBlock() {
            @Override public SceneBlock load(int id, Bindings context) {
                groups = Map.of(group.id, group);
                return this;
            }
        });
        var manager = scene.getScriptManager();
        var index = manager.getGroupGrids().get(0);
        assertTrue(index.getNearbyGroups(0, valid.pos).contains(group.id));
        assertTrue(index.getNearbyGroups(0, group.pos).contains(group.id));
        assertEquals(2, index.grid.size());
        var suite = new SceneSuite();
        suite.sceneRegions = List.of(missing, valid);
        var registered = new HashMap<Integer, EntityRegion>();
        replaceField(SceneScriptManager.class, manager, "regions", registered);
        manager.registerRegionInGroupSuite(group, suite);
        assertEquals(1, registered.size());
        assertEquals(valid.config_id, registered.values().iterator().next().getConfigId());
    }

    @Test
    void aBlockedGridCannotStopTicksOrPublishAnEmptyWorld() throws Exception {
        var started = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var loads = new AtomicInteger();
        var scene = isolated(new SceneBlock() {
            @Override public SceneBlock load(int id, Bindings context) {
                loads.incrementAndGet();
                started.countDown();
                try {
                    if (!release.await(8, TimeUnit.SECONDS)) throw new AssertionError("Grid barrier timed out");
                } catch (InterruptedException error) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(error);
                }
                return this;
            }
        });
        var held = SceneGroup.of(133003001);
        held.block_id = 3003;
        scene.getLoadedGroups().add(held);
        var callbacks = new AtomicInteger();
        scene.runWhenFinished(callbacks::incrementAndGet);
        var tick = Executors.newSingleThreadExecutor();
        try {
            var first = tick.submit(scene::onTick);
            assertTrue(started.await(4, TimeUnit.SECONDS));
            first.get(2, TimeUnit.SECONDS);
            assertFalse(scene.getScriptManager().prepareGroupGrids());
            tick.submit(scene::onTick).get(2, TimeUnit.SECONDS);
            assertFalse(scene.isFinishedLoading());
            assertEquals(0, callbacks.get());
            assertEquals(0, unloaded.get());
            assertTrue(scene.getLoadedGroups().contains(held));
            release.countDown();
            assertEquals(6, scene.getScriptManager().getGroupGrids().size());
            replaceField(Scene.class, scene, "lastStreamCheck", 0L);
            scene.onTick();
            assertEquals(1, loads.get());
            assertEquals(1, callbacks.get());
            assertEquals(1, unloaded.get());
        } finally {
            release.countDown();
            tick.shutdown();
            assertTrue(tick.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void aFailedBackgroundLoadCanBeRetried() throws Exception {
        var loads = new AtomicInteger();
        var scene = isolated(new SceneBlock() {
            @Override public SceneBlock load(int id, Bindings context) {
                if (loads.incrementAndGet() == 1) throw new IllegalStateException("Controlled failure");
                return this;
            }
        });
        var scripts = scene.getScriptManager();
        var failure = assertThrows(CompletionException.class, scripts::getGroupGrids);
        assertInstanceOf(IllegalStateException.class, failure.getCause());
        assertEquals(6, scripts.getGroupGrids().size());
        assertTrue(scripts.prepareGroupGrids());
        assertEquals(2, loads.get());
    }

    @Test
    void sceneOverridesCannotReuseAnotherWorldGrid() throws Exception {
        var count = new AtomicInteger();
        class CustomBlock extends SceneBlock {
            @Override public SceneBlock load(int id, Bindings context) {
                count.incrementAndGet();
                return this;
            }
        }
        var first = isolated(new CustomBlock()).getScriptManager();
        var second = isolated(new CustomBlock()).getScriptManager();
        var original = first.getGroupGrids();
        assertSame(original, first.getGroupGrids());
        assertNotSame(original, second.getGroupGrids());
        assertEquals(2, count.get());
    }
}
