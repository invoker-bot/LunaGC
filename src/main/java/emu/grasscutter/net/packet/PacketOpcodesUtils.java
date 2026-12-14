package emu.grasscutter.net.packet;

import emu.grasscutter.*;
import emu.grasscutter.utils.JsonUtils;
import it.unimi.dsi.fastutil.ints.*;
import java.io.*;
import java.util.*;
import java.util.stream.Collectors;

public class PacketOpcodesUtils {
    public static final Set<Integer> LOOP_PACKETS =
            Set.of(
                    PacketOpcodes.PingReq,
                    PacketOpcodes.PingRsp,
                    PacketOpcodes.WorldPlayerRTTNotify,

                    PacketOpcodes.CombatInvocationsNotify,
                    PacketOpcodes.WorldOwnerBlossomScheduleInfoNotify,
                    PacketOpcodes.PlayerTimeNotify,
                    PacketOpcodes.PlayerGameTimeNotify,
                    PacketOpcodes.AvatarPropNotify,
                    PacketOpcodes.AvatarSatiationDataNotify,

                    PacketOpcodes.SceneTimeNotify,
                    PacketOpcodes.PlayerSetPauseReq,
                    PacketOpcodes.PlayerSetPauseRsp,
                    PacketOpcodes.UnionCmdNotify);
    private static final Int2ObjectMap<String> opcodeMap;

    static {
        opcodeMap = new Int2ObjectOpenHashMap<>();

        var fields = PacketOpcodes.class.getFields();
        for (var f : fields) {
            if (f.getType().equals(int.class)) {
                try {
                    opcodeMap.put(f.getInt(null), f.getName());
                } catch (Exception exception) {
                    exception.printStackTrace();
                }
            }
        }
    }

    public static String getOpcodeName(int opcode) {
        if (opcode <= 0) return "UNKNOWN";
        return opcodeMap.getOrDefault(opcode, "UNKNOWN");
    }

    /** Negative IDs in the generated 7.2 profile are unique per message, for diagnostics only. */
    public static String diagnosticName(BasePacket packet) {
        if (packet.getClass() == BasePacket.class && packet.getOpcode() < 0
                && BuildConfig.VERSION.equals("7.2.0")) {
            var declaration = opcodeMap.get(packet.getOpcode());
            if (declaration != null) return "Packet" + declaration;
        }
        return packet.getClass().getSimpleName();
    }

    public static void dumpPacketIds() {
        try (var writer = new FileWriter("./PacketIds_" + GameConstants.VERSION + ".json")) {

            var packetIds =
                    opcodeMap.int2ObjectEntrySet().stream()
                            .filter(e -> e.getIntKey() > 0)
                            .collect(
                                    Collectors.toMap(
                                            Int2ObjectMap.Entry::getIntKey,
                                            Int2ObjectMap.Entry::getValue,
                                            (k, v) -> v,
                                            TreeMap::new));

            writer.write(JsonUtils.encode(packetIds));
            Grasscutter.getLogger().info("Dumped packet IDs.");
        } catch (IOException exception) {
            exception.printStackTrace();
        }
    }
}
