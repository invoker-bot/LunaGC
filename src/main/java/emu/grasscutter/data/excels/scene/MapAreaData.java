package emu.grasscutter.data.excels.scene;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/** Map overlay identifiers are independent of world exploration areas and scene limits. */
@ResourceType(name = "MapAreaConfigData.json")
public final class MapAreaData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;
}
