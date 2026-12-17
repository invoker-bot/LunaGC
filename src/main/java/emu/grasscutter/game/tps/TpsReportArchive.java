package emu.grasscutter.game.tps;

import static emu.grasscutter.game.tps.TpsReportReceipt.require;

import com.google.protobuf.InvalidProtocolBufferException;
import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.net.proto.AbilityMetaUpdateTpsWeaponAmmunitionOuterClass.AbilityMetaUpdateTpsWeaponAmmunition;
import emu.grasscutter.net.proto.TpsAmmunitionChangeOuterClass.TpsAmmunitionChange;
import emu.grasscutter.net.proto.TpsWeaponAccessoryInfoOuterClass.TpsWeaponAccessoryInfo;

/**
 * Persisted receipts retain the original invocation, even after a protocol upgrade or rollback.
 * Project only the fields used by receipt validation. Live traffic uses the active generated schema.
 */
final class TpsReportArchive {
    private TpsReportArchive() {}

    static AbilityMetaUpdateTpsWeaponAmmunition read(byte[] original)
            throws InvalidProtocolBufferException {
        var envelope = UnknownFieldSet.parseFrom(original);
        boolean oldEnvelope = envelope.hasField(8);
        require(oldEnvelope != envelope.hasField(2), "TPS 上报缺少唯一的技能数据。");
        require(number(envelope, oldEnvelope ? 13 : 7) > 0, "TPS 上报缺少实体。");
        // Direct game-system calls can omit the outer argument. An explicit one must match.
        int argument = oldEnvelope ? 10 : 1;
        require(!envelope.hasField(argument) || number(envelope, argument) == 31,
                "TPS 上报不是弹药更新。");
        var payload = envelope.getField(oldEnvelope ? 8 : 2).getLengthDelimitedList();
        require(payload.size() == 1, "TPS 上报包含重复或无效的技能数据。");
        var body = UnknownFieldSet.parseFrom(payload.get(0));

        // Early 7.2 servers already used the new envelope but still saved 7.1 ammunition payloads.
        // Field 8 is a repeated magazine in 7.1 and a scalar update type in 7.2.
        boolean old = body.hasField(9) || !body.getField(8).getLengthDelimitedList().isEmpty();
        boolean current = body.hasField(2) || body.hasField(15);
        require(old != current && (!oldEnvelope || old), "TPS 上报的弹药字段版本不一致。");
        var update = AbilityMetaUpdateTpsWeaponAmmunition.newBuilder()
                .setUpdateTypeValue(number(body, old ? 3 : 8));
        for (var bytes : body.getField(old ? 9 : 2).getLengthDelimitedList()) {
            var change = UnknownFieldSet.parseFrom(bytes);
            update.addAmmunitionList(TpsAmmunitionChange.newBuilder()
                    .setAmmunitionConfigId(number(change, old ? 7 : 6))
                    .setChangeCount(number(change, old ? 12 : 2)));
        }
        for (var bytes : body.getField(old ? 8 : 15).getLengthDelimitedList()) {
            var magazine = UnknownFieldSet.parseFrom(bytes);
            update.addAccessoryList(TpsWeaponAccessoryInfo.newBuilder()
                    .setAmmunitionType(number(magazine, old ? 7 : 6))
                    .setCurrentAmmunition(number(magazine, old ? 14 : 7)));
        }
        return update.build();
    }

    private static int number(UnknownFieldSet message, int tag) {
        if (!message.hasField(tag)) return 0;
        var values = message.getField(tag).getVarintList();
        require(values.size() == 1, "TPS 上报包含重复或无效的数值。");
        return values.get(0).intValue();
    }
}
