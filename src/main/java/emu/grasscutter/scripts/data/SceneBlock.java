package emu.grasscutter.scripts.data;

import com.github.davidmoten.rtreemulti.RTree;
import com.github.davidmoten.rtreemulti.geometry.*;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.world.Position;
import emu.grasscutter.scripts.*;
import emu.grasscutter.server.event.game.SceneBlockLoadedEvent;
import java.util.Map;
import java.util.stream.Collectors;
import javax.script.*;
import lombok.*;

@ToString
@Setter
public class SceneBlock {
    public int id;
    public Position max;
    public Position min;

    public int sceneId;
    public Map<Integer, SceneGroup> groups;
    public RTree<SceneGroup, Geometry> sceneGroupIndex;

    private transient boolean loaded; // Not an actual variable in the scripts either

    public synchronized boolean isLoaded() {
        return this.loaded;
    }

    public synchronized void setLoaded(boolean loaded) {
        this.loaded = loaded;
    }

    public boolean contains(Position pos) {
        int range = Grasscutter.getConfig().server.game.loadEntitiesForPlayerRange;
        return pos.getX() <= (this.max.getX() + range)
                && pos.getX() >= (this.min.getX() - range)
                && pos.getZ() <= (this.max.getZ() + range)
                && pos.getZ() >= (this.min.getZ() - range);
    }

    public synchronized SceneBlock load(int sceneId, Bindings bindings) {
        if (this.loaded) {
            return this;
        }
        this.sceneId = sceneId;

        CompiledScript cs =
                ScriptLoader.getScript(
                        "Scene/" + sceneId + "/scene" + sceneId + "_block" + this.id + ".lua");

        if (cs == null) {
            return null;
        }

        // Eval script
        try {
            // All blocks of a scene share a Lua context. Capture this script's table before
            // another block can replace "groups" in that context.
            Object table;
            synchronized (bindings) {
                ScriptLoader.eval(cs, bindings);
                table = bindings.get("groups");
            }
            this.groups = ScriptLoader.getSerializer().toList(SceneGroup.class, table).stream()
                    .collect(Collectors.toMap(x -> x.id, y -> y, (a, b) -> a));

            this.groups.values().forEach(g -> g.block_id = this.id);

            this.sceneGroupIndex =
                    SceneIndexManager.buildIndex(3, this.groups.values(), g -> g.pos.toPoint());
            this.setLoaded(true);
            new SceneBlockLoadedEvent(this).call();
        } catch (ScriptException exception) {
            Grasscutter.getLogger()
                    .error(
                            "An error occurred while loading block " + this.id + " in scene " + sceneId,
                            exception);
            return null;
        }
        Grasscutter.getLogger().trace("Successfully loaded block {} in scene {}.", this.id, sceneId);
        return this;
    }

    public Rectangle toRectangle() {
        return Rectangle.create(this.min.toXZDoubleArray(), this.max.toXZDoubleArray());
    }
}
