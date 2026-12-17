package emu.grasscutter.game.mail;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.*;
import org.junit.jupiter.api.Test;

class MailProtocolTest {
    @Test
    void responsesUseObservedWireTags() {
        var descriptor = GetAllMailRspOuterClass.GetAllMailRsp.getDescriptor();
        assertEquals(forVersion(15, 14), descriptor.findFieldByName("mail_list").getNumber());
        assertEquals(forVersion(14, 6), descriptor.findFieldByName("is_collected").getNumber());
        assertEquals(7, descriptor.findFieldByName("is_truncated").getNumber());
        assertEquals(forVersion(1, 15), descriptor.findFieldByName("retcode").getNumber());
        var pages = GetAllMailResultNotifyOuterClass.GetAllMailResultNotify.getDescriptor();
        assertEquals(forVersion(5, 14), pages.findFieldByName("page_index").getNumber());
        assertEquals(forVersion(12, 4), pages.findFieldByName("total_page_count").getNumber());
    }

    @Test
    void requestsUseTheClientWritersRatherThanLegacyDescriptors() throws Exception {
        assertTrue(
                GetAllMailReqOuterClass.GetAllMailReq.parseFrom(fixture("1001", "3001")).getIsCollected());
        assertTrue(
                GetAllMailNotifyOuterClass.GetAllMailNotify.parseFrom(fixture("1001", "0801")).getIsCollected());
        assertEquals(forVersion(5495, 3607), PacketOpcodes.GetAllMailReq);
        assertEquals(forVersion(28960, 8992), PacketOpcodes.GetAllMailNotify);
        assertEquals(forVersion(3404, 29775), PacketOpcodes.GetMailItemReq);
        assertEquals(forVersion(3042, 24171), PacketOpcodes.DelMailReq);
        assertEquals(forVersion(8592, 6678), PacketOpcodes.ReadMailNotify);
        assertEquals(
                7, DelMailReqOuterClass.DelMailReq.parseFrom(fixture("620107", "3a0107")).getMailIdList(0));
        assertEquals(
                7,
                ReadMailNotifyOuterClass.ReadMailNotify.parseFrom(fixture("720107", "320107")).getMailIdList(0));
    }
}
