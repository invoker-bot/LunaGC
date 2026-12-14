package emu.grasscutter.server.packet.send;

import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.codex.CodexAnimalData.CountType;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumRspOuterClass.QueryCodexMonsterBeKilledNumRsp;

import java.util.List;

public class PacketQueryCodexMonsterBeKilledNumRsp extends BasePacket {

    public PacketQueryCodexMonsterBeKilledNumRsp(Player player, List<Integer> codexList) {
        super(PacketOpcodes.QueryCodexMonsterBeKilledNumRsp);
        QueryCodexMonsterBeKilledNumRsp.Builder proto =
                QueryCodexMonsterBeKilledNumRsp.newBuilder();

        var unlocked = player.getCodex().animalSnapshot();
        for (Integer animal : codexList) {
            if (animal == null || animal <= 0 || !unlocked.containsKey(animal)) continue;
            var definition = GameData.getCodexAnimalDataMap().get(animal.intValue());
            if (definition == null || definition.isRetired()) continue;
            var stored = unlocked.get(animal);
            int count = stored == null ? 0 : Math.max(0, stored);
            boolean capture = definition.counts(CountType.CODEX_COUNT_TYPE_CAPTURE);
            boolean killOrFish = definition.counts(CountType.CODEX_COUNT_TYPE_KILL)
                    || definition.counts(CountType.CODEX_COUNT_TYPE_FISH);
            // The client indexes both lists with each ID, including zero-valued entries.
            proto.addCodexIdList(animal)
                    .addBeKilledNumList(killOrFish ? count : 0)
                    .addBeCapturedNumList(capture ? count : 0);
        }

        this.setData(proto);
    }
}
