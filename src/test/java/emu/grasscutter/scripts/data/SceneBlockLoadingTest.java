package emu.grasscutter.scripts.data;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.Grasscutter;
import emu.grasscutter.scripts.ScriptLoader;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.script.SimpleBindings;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class SceneBlockLoadingTest {
    @BeforeAll
    static void initialize() throws Exception {
        Grasscutter.getConfig();
        if (ScriptLoader.getEngine() == null) ScriptLoader.init();
    }

    @Test
    void aBlockIsNotPublishedWhileItsGroupsAreStillBeingRead() {
        var block = new SceneBlock();
        block.id = 3003;
        var readGroups = new AtomicBoolean();
        var bindings = new SimpleBindings() {
            @Override
            public Object get(Object key) {
                if ("groups".equals(key)) {
                    readGroups.set(true);
                    assertFalse(block.isLoaded(), "A second reader could see a null group map");
                }
                return super.get(key);
            }
        };
        assertSame(block, block.load(3, bindings));
        assertTrue(readGroups.get());
        assertTrue(block.isLoaded());
        assertNotNull(block.sceneGroupIndex);
        assertEquals(3003, block.groups.get(133003001).block_id);
        var groups = block.groups;
        assertSame(block, block.load(3, bindings));
        assertSame(groups, block.groups);
    }

    @Test
    void missingScriptCannotTurnIntoASuccessOnTheNextLookup() {
        var block = new SceneBlock();
        block.id = Integer.MAX_VALUE;
        var context = new SimpleBindings();
        assertNull(block.load(3, context));
        assertFalse(block.isLoaded());
        assertNull(block.load(3, context));
    }
}
