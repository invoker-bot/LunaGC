package emu.grasscutter.data.excels.scene;

import emu.grasscutter.data.GameResource;
import emu.grasscutter.data.ResourceType;
import lombok.Getter;

/** Client boundary polygons have their own ids, independent of map exploration areas. */
@Getter
@ResourceType(name = "LimitRegionExcelConfigData.json")
public final class LimitRegionData extends GameResource {
    @Getter(onMethod_ = @Override)
    private int id;
    private int sceneId;
    private int order;
    private String type;
    private String openstate;
    private boolean hidePaimon;

    public boolean isWorldBoundary() {
        return id > 0 && sceneId > 0
                && "LIMIT_REGION_TYPE_BIGWORLD".equals(type)
                && !hidePaimon && openstate != null && !openstate.isBlank();
    }
}
