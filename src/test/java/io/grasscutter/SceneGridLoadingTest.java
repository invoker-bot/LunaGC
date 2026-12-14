package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.scene.SceneData;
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
