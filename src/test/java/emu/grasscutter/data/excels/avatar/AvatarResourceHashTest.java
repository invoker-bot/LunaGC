package emu.grasscutter.data.excels.avatar;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class AvatarResourceHashTest {
    private final Gson gson = new Gson();

    @Test
    void readsExactUint64BitsFromBothResourceFormats() {
        String json = """
                {"prefabPathHash":18446744073709551615,
                 "prefabPathRemoteHash":"16695703219052983255",
                 "controllerPathHash":9223372036854775808,
                 "controllerPathRemoteHash":"-2",
                 "combatConfigHash":6539404732335195385}
                """;
        var data = gson.fromJson(JsonParser.parseString(json), AvatarData.class);
        assertEquals(-1L, data.getPrefabPathHash());
        assertEquals("16695703219052983255", Long.toUnsignedString(data.getPrefabPathRemoteHash()));
        assertEquals(Long.MIN_VALUE, data.getControllerPathHash());
        assertEquals(-2L, data.getControllerPathRemoteHash());
        assertEquals(6539404732335195385L, data.getCombatConfigHash());
    }

    @Test
    void absentFieldsStayEmptyAndOutOfRangeValuesNeverWrap() {
        assertEquals(0, gson.fromJson("{}", AvatarData.class).getPrefabPathHash());
        assertThrows(NumberFormatException.class, () -> gson.fromJson(
                "{\"prefabPathHash\":18446744073709551616}", AvatarData.class));
    }
}
