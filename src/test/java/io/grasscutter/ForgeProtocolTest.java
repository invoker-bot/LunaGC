package io.grasscutter;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import com.google.protobuf.UnknownFieldSet;

import emu.grasscutter.net.proto.ForgeQueueDataOuterClass.ForgeQueueData;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.send.PacketForgeStartRsp;

import org.junit.jupiter.api.Test;

import java.util.List;

/** ForgeQueueData uses the tags the client reader stores on the queue object. */
public final class ForgeProtocolTest {

    @Test
    public void startAcknowledgementUsesTheNativePacketId() {
        // 7.1 type 33210 posts the forge-start event with CmdId 7643.
        assertEquals(forVersion(7643, 1759), new PacketForgeStartRsp(Retcode.RET_SUCC).getOpcode());
    }

    @Test
    public void startFailureUsesTheNativeRetcodeTag() throws Exception {
        var packet = new PacketForgeStartRsp(Retcode.RET_FORGE_QUEUE_FULL);
        var fields = UnknownFieldSet.parseFrom(packet.getData());
        assertEquals(
                List.of((long) Retcode.RET_FORGE_QUEUE_FULL.getNumber()),
                fields.getField(forVersion(8, 14)).getVarintList());
        assertEquals(1, fields.asMap().size());
    }

    @Test
    public void queueEntryUsesTheNativeFieldTags() {
        // 7.1 Reader 0x14820f340: forge 0x08, avatar 0x10, unfinished 0x18, total time 0x38,
        // queue 0x48, finished 0x50, next time 0x68.
        byte[] encoded =
                ForgeQueueData.newBuilder()
                        .setForgeId(1)
                        .setAvatarId(2)
                        .setUnfinishCount(3)
                        .setTotalFinishTimestamp(4)
                        .setQueueId(5)
                        .setFinishCount(6)
                        .setNextFinishTimestamp(7)
                        .build()
                        .toByteArray();

        assertArrayEquals(
                fixture("0801100218033804480550066807", "1001180638054802580470077803"),
                encoded);
    }

    @Test
    public void queueIdIsTheDictionaryKey() throws Exception {
        // 7.1 Page lookup and the notify merger both read field 9 at object +0x30.
        ForgeQueueData data = ForgeQueueData.parseFrom(fixture("4802080e5001", "3802100e1801"));

        assertEquals(2, data.getQueueId());
        assertEquals(14, data.getForgeId());
        assertEquals(1, data.getFinishCount());
        assertEquals(0, data.getUnfinishCount());
    }
}
