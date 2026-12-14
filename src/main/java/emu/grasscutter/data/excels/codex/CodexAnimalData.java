package emu.grasscutter.data.excels.codex;

import com.google.gson.annotations.SerializedName;
import emu.grasscutter.data.*;
import lombok.Getter;

@ResourceType(name = {"AnimalCodexExcelConfigData.json"})
@Getter
public class CodexAnimalData extends GameResource {
    @Getter(onMethod_ = @Override)
    @SerializedName(value = "id", alternate = {"Id"})
    private int id;

    private String type;
    private int describeId;
    private int sortOrder;
    @SerializedName("isDisuse")
    private boolean retired;

    @SerializedName(
            value = "countType",
            alternate = {"OCCLHPBCDGL"})
    private CountType countType;

    public enum CountType {
        CODEX_COUNT_TYPE_KILL,
        CODEX_COUNT_TYPE_CAPTURE,
        CODEX_COUNT_TYPE_FISH,
        CODEX_COUNT_TYPE_NONE
    }

    public boolean counts(CountType event) {
        return !retired && countType != null && countType != CountType.CODEX_COUNT_TYPE_NONE
                && countType == event;
    }
}
