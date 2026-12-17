package emu.grasscutter.game.systems;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.Opcodes;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.server.packet.recv.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class WeaponUpgradeProtocolTest {
  @Test
  void nativeWeaponUpgradeRequestIsRegistered() {
    // 7.1 BAMJGGCALOL packet getter 0x14c9f9bd0 returns 0x5529.
    assertEquals(forVersion(21801, 5955), PacketOpcodes.WeaponUpgradeReq);
    assertEquals(forVersion(21801, 5955), HandlerWeaponUpgradeReq.class.getAnnotation(Opcodes.class).value());
  }

  @Test
  void nativeReturnPreviewRequestIsRegistered() {
    // 7.1 GOEOJKJAIGF packet getter 0x14807dc30 returns 0x1be9.
    assertEquals(forVersion(7145, 20346), PacketOpcodes.CalcWeaponUpgradeReturnItemsReq);
    assertEquals(
        forVersion(7145, 20346), HandlerCalcWeaponUpgradeReturnItemsReq.class.getAnnotation(Opcodes.class).value());
  }

  @Test
  void upgradeReadsNativeGuidAndBothKindsOfMaterials() throws Exception {
    // 7.1 writer 0x14c9f97d0: target tag 0x28; codecs 0x7a (GUIDs), 0x42 (items).
    var req =
        WeaponUpgradeReqOuterClass.WeaponUpgradeReq.parseFrom(
            fixture("28ac027a04ad02ae02420608cdac061003", "78ac021204ad02ae025a0608cdac061003"));
    assertEquals(300, req.getTargetWeaponGuid());
    assertEquals(List.of(301L, 302L), req.getFoodWeaponGuidListList());
    assertEquals(104013, req.getItemParamList(0).getItemId());
    assertEquals(3, req.getItemParamList(0).getCount());
  }

  @Test
  void previewReadsItsDistinctNativeMaterialFields() throws Exception {
    // 7.1 writer 0x14807dc40: target tag 0x08; codecs 0x72 (GUIDs), 0x52 (items).
    var req =
        CalcWeaponUpgradeReturnItemsReqOuterClass.CalcWeaponUpgradeReturnItemsReq.parseFrom(
            fixture("08ac027204ad02ae02520608cdac061003", "20ac021204ad02ae02320608cdac061003"));
    assertEquals(300, req.getTargetWeaponGuid());
    assertEquals(List.of(301L, 302L), req.getFoodWeaponGuidListList());
    assertEquals(104013, req.getItemParamList(0).getItemId());
    assertEquals(3, req.getItemParamList(0).getCount());
  }

  @Test
  void upgradeAndPreviewResponsesStillMatchNativeReaders() throws Exception {
    var upgrade =
        WeaponUpgradeRspOuterClass.WeaponUpgradeRsp.parseFrom(
            fixture("100550ac0248017002220608cdac061003", "280538ac0278012002420608cdac061003"));
    assertEquals(5, upgrade.getCurLevel());
    assertEquals(2, upgrade.getOldLevel());
    assertEquals(300, upgrade.getTargetWeaponGuid());
    assertEquals(1, upgrade.getRetcode());
    assertEquals(3, upgrade.getItemParamList(0).getCount());
    var preview =
        CalcWeaponUpgradeReturnItemsRspOuterClass.CalcWeaponUpgradeReturnItemsRsp.parseFrom(
            fixture("50ac0230011a0608cdac061003", "28ac027001120608cdac061003"));
    assertEquals(300, preview.getTargetWeaponGuid());
    assertEquals(1, preview.getRetcode());
    assertEquals(3, preview.getItemParamList(0).getCount());
  }
}
