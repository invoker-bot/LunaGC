package io.grasscutter;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import emu.grasscutter.net.proto.PlayerCookReqOuterClass.PlayerCookReq;
import emu.grasscutter.net.proto.PlayerCookRspOuterClass.PlayerCookRsp;
import org.junit.jupiter.api.Test;

/** Independent manual and automatic cooking vectors from the client writers. */
public final class CookProtocolTest {

    @Test
    public void autoCookRequestKeepsTheSliderCount() throws Exception {
        // 7.2 uses slots 2 and 13 for the two controller arguments (offsets 0x270, 0x274).
        // Their historical names only distinguish the arguments in call order.
        PlayerCookReq req =
                PlayerCookReq.parseFrom(ClientWire.fixture("20053007380350097064", "10033007406460056809"));

        assertEquals(5, req.getKLACBPCPCMJ());
        assertEquals(0, req.getJJPABEHGMCH());
        assertEquals(7, req.getAssistAvatar());
        assertEquals(3, req.getDDACKLBMIKL());
        assertEquals(9, req.getOLLOPKLIIAC());
        assertEquals(100, req.getRecipeId());
    }

    @Test
    public void manualCookRequestReadsQualityAndASingleDish() throws Exception {
        // Manual cooking includes the quality and always requests a single dish.
        PlayerCookReq req = PlayerCookReq.parseFrom(ClientWire.fixture("08022001700e", "2002400e6001"));

        assertEquals(2, req.getJJPABEHGMCH());
        assertEquals(1, req.getKLACBPCPCMJ());
        assertEquals(14, req.getRecipeId());
    }

    @Test
    public void responsesUseTheNativeQualityAndCountTags() {
        byte[] encoded =
                PlayerCookRsp.newBuilder().setQteQuality(3).setCookCount(5).build().toByteArray();

        assertArrayEquals(ClientWire.fixture("30034005", "08037005"), encoded);
    }
}
