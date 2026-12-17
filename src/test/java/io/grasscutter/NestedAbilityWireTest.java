package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.proto.AbilityActionCreateGadgetOuterClass.AbilityActionCreateGadget;
import emu.grasscutter.net.proto.AbilityActionGenerateElemBallOuterClass.AbilityActionGenerateElemBall;
import emu.grasscutter.net.proto.AbilityActionSetRandomOverrideMapValueOuterClass.AbilityActionSetRandomOverrideMapValue;
import emu.grasscutter.net.proto.AbilityActionSummonOuterClass.AbilityActionSummon;
import emu.grasscutter.net.proto.AbilityMetaAddAbilityOuterClass.AbilityMetaAddAbility;
import emu.grasscutter.net.proto.AbilityMetaReInitOverrideMapOuterClass.AbilityMetaReInitOverrideMap;
import emu.grasscutter.net.proto.AbilityMetaSetKilledStateOuterClass.AbilityMetaSetKilledState;
import emu.grasscutter.net.proto.AbilityMetaSpecialEnergyOuterClass.AbilityMetaSpecialEnergy;
import emu.grasscutter.net.proto.AbilityMetaUpdateMoonOvergrowValueOuterClass.AbilityMetaUpdateMoonOvergrowValue;
import emu.grasscutter.net.proto.ModifierPropertyOuterClass.ModifierProperty;
import emu.grasscutter.server.packet.send.PacketTeamMoonPhaseChangeNotify;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** AbilityInvokeEntry.ability_data is bytes. An envelope round trip cannot check these payloads. */
class NestedAbilityWireTest {
    @Test
    void summonsAndGadgetsKeepWorldPositionSeparateFromRotation() throws Exception {
        var summon = AbilityActionSummon.parseFrom(fixture(
                "52050d000000405a050d0000803f", "22050d000000403a050d0000803f"));
        assertEquals(1, summon.getPos().getX());
        assertEquals(2, summon.getRot().getX());
        var gadget = AbilityActionCreateGadget.parseFrom(fixture(
                "3a050d000000404a050d0000803f7003", "08031a050d000000406a050d0000803f"));
        assertEquals(3, gadget.getRoomId());
        assertEquals(summon.getPos(), gadget.getPos());
        assertEquals(summon.getRot(), gadget.getRot());
        var ball = AbilityActionGenerateElemBall.parseFrom(fixture(
                "10035a050d0000803f72050d00000040", "100352050d0000803f5a050d00000040"));
        assertEquals(3, ball.getRoomId());
        assertEquals(summon.getPos(), ball.getPos());
        assertEquals(summon.getRot(), ball.getRot());
    }

    @Test
    void scalarActionsUseTheirOwnWireLayouts() throws Exception {
        assertTrue(AbilityMetaSetKilledState.parseFrom(fixture("4801", "1001")).getKilled());
        assertEquals(1f, AbilityActionSetRandomOverrideMapValue.parseFrom(
                fixture("250000803f", "0d0000803f")).getRandomValue());
        assertEquals(1f, AbilityMetaSpecialEnergy.parseFrom(
                fixture("350000803f", "2d0000803f")).getValue());
        var moon = AbilityMetaUpdateMoonOvergrowValue.parseFrom(
                fixture("2801350000803f", "50015d0000803f"));
        assertEquals(1, moon.getUpdateTypeValue());
        assertEquals(1f, moon.getValue());
    }

    @Test
    void appliedAbilityAndOverrideEntriesKeepTheirInnerValues() throws Exception {
        assertEquals(11, AbilityMetaAddAbility.parseFrom(fixture("6a02200b", "7a02200b"))
                .getAbility().getInstancedAbilityId());
        var overrides = AbilityMetaReInitOverrideMap.parseFrom(
                fixture("6a051d0000803f", "4a051d0000803f"));
        assertEquals(1f, overrides.getOverrideMap(0).getFloatValue());
        var property = ModifierProperty.parseFrom(
                fixture("5200650000803f", "5a006d0000803f"));
        assertTrue(property.hasKey());
        assertEquals(1f, property.getValue());
    }

    @Test
    void partyMoonLevelAndTypeUseSeparateFields() throws Exception {
        var wire = UnknownFieldSet.parseFrom(new PacketTeamMoonPhaseChangeNotify(2).getData());
        int type = forVersion(50002, 7);
        int level = forVersion(50001, 5);
        assertEquals(Set.of(level, type), wire.asMap().keySet());
        assertEquals(2L, wire.getField(level).getVarintList().get(0));
        assertEquals(10000L, wire.getField(type).getVarintList().get(0));
    }
}
