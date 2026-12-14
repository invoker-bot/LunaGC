package emu.grasscutter.scripts.data;

import lombok.*;

@Setter
@Getter
@NoArgsConstructor
// todo find way to deserialize from lua with final fields, maybe with the help of Builder?
public final class SceneTrigger {
    private String name;
    private int config_id;
    private int event;
    private int trigger_count = 1;
    private String source;
    private String condition;
    private String action;
    private String tag;

    public transient SceneGroup currentGroup;
    private boolean preserved;

    private int groupId() {
        return currentGroup == null ? 0 : currentGroup.id;
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof SceneTrigger other
                && groupId() == other.groupId()
                && java.util.Objects.equals(name, other.name);
    }

    @Override
    public int hashCode() {
        return 31 * groupId() + java.util.Objects.hashCode(name);
    }

    @Override
    public String toString() {
        return "SceneTrigger{"
                + "name='"
                + name
                + '\''
                + ", config_id="
                + config_id
                + ", event="
                + event
                + ", source='"
                + source
                + '\''
                + ", condition='"
                + condition
                + '\''
                + ", action='"
                + action
                + '\''
                + ", trigger_count='"
                + trigger_count
                + '\''
                + '}';
    }
}
