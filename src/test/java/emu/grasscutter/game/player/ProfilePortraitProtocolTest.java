package emu.grasscutter.game.player;

import static io.grasscutter.ClientWire.*;
import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.net.packet.PacketHandler;
import emu.grasscutter.net.proto.GetAllUnlockProfileDataRspOuterClass.GetAllUnlockProfileDataRsp;
import emu.grasscutter.net.proto.GetProfilePictureDataRspOuterClass.GetProfilePictureDataRsp;
import emu.grasscutter.net.proto.ProfilePictureOuterClass.ProfilePicture;
import emu.grasscutter.net.proto.SetPlayerHeadFrameReqOuterClass.SetPlayerHeadFrameReq;
import emu.grasscutter.net.proto.SetPlayerHeadFrameRspOuterClass.SetPlayerHeadFrameRsp;
import emu.grasscutter.net.proto.SetPlayerHeadImageReqOuterClass.SetPlayerHeadImageReq;
import emu.grasscutter.net.proto.SetPlayerHeadImageRspOuterClass.SetPlayerHeadImageRsp;
import emu.grasscutter.net.proto.SocialDetailOuterClass.SocialDetail;
import emu.grasscutter.server.game.GameServerPacketHandler;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import org.junit.jupiter.api.*;

class ProfilePortraitProtocolTest {
    @BeforeAll
    static void bootstrap() throws Exception {
        Class.forName("emu.grasscutter.Grasscutter");
    }

    @Test
    void portraitFrameAndNamecardRequestsAreRegistered() throws Exception {
        var registry = new GameServerPacketHandler(PacketHandler.class);
        var field = GameServerPacketHandler.class.getDeclaredField("handlers");
        field.setAccessible(true);
        var handlers = (Int2ObjectMap<?>) field.get(registry);
        // Literal getters MLHHHHIAGOF / IEAEDEPOEHM / EGBGKBEJNKI / OCLEKCLPLAL.
        for (int opcode : V72 ? new int[] {22526, 29096, 21907, 812}
                : new int[] {6969, 21517, 4179, 5683}) {
            assertNotNull(handlers.get(opcode), "Missing native profile request " + opcode);
        }
    }

    @Test
    void nativeSelectionReadsPictureId() throws Exception {
        // MLHHHHIAGOF writer/readers: picture id's tag is 0x40.
        assertEquals(
                100, SetPlayerHeadImageReq.parseFrom(fixture("4064", "1864")).getProfilePictureId());
    }

    @Test
    void profilePictureKeepsFrameAvatarPictureAndCostumeFieldsDistinct() throws Exception {
        // MFDLDKCDGCF writer 0x150974660: offsets 24/18/20/1c -> tags 08/10/18/20.
        var portrait = ProfilePicture.parseFrom(fixture("080b101518642016", "081510161864200b"));
        assertEquals(11, portrait.getProfileFrameId());
        assertEquals(21, portrait.getAvatarId());
        assertEquals(100, portrait.getProfilePictureId());
        assertEquals(22, portrait.getCostumeId());
    }

    @Test
    void nativePictureResponseReadsFailure() throws Exception {
        // KOFOEMBDLMO reader 0x14b48f3f0: retcode=6, profile picture=14.
        assertEquals(
                401, SetPlayerHeadImageRsp.parseFrom(fixture("309103", "189103")).getRetcode());
    }

    @Test
    void birthdayNeverBecomesAPictureOrAFrame() throws Exception {
        // IIBOEFCLJEA is Birthday, including SetPlayerBirthdayReq (27497).
        var detail = SocialDetail.parseFrom(new byte[] {0x32, 4, 8, 10, 16, 8});
        assertEquals(10, detail.getBirthday().getMonth());
        assertEquals(8, detail.getBirthday().getDay());
        assertFalse(detail.hasProfilePicture());
    }

    @Test
    void nativeFrameSelectionAndResponseUseTheirOwnFields() throws Exception {
        // IEAEDEPOEHM writes tag 0x48; BGLAIJBKLAJ reads 0x1a / 0x78.
        var request = SetPlayerHeadFrameReq.parseFrom(fixture("48b58d06", "10b58d06"));
        assertEquals(100021, request.getProfileFrameId());
        var response = SetPlayerHeadFrameRsp.parseFrom(fixture("1a02080b7805", "3202200b7805"));
        assertEquals(11, response.getProfilePicture().getProfileFrameId());
        assertEquals(5, response.getRetcode());
    }

    @Test
    void nativeProfileListKeepsPicturesAndFramesInSeparatePackedLists() throws Exception {
        // MFLHNBCGNJP reader accepts tags 0x20/0x22 and 0x78/0x7a, with retcode=9.
        if (V72) {
            var list = GetProfilePictureDataRsp.parseFrom(
                    java.util.HexFormat.of().parseHex("2a03a08d0672020164"));
            assertEquals(java.util.List.of(1, 100), list.getSpecialProfilePictureListList());
            assertEquals(java.util.List.of(100000), list.getUnlockedProfileFrameListList());
            assertEquals(0, list.getRetcode());
            return;
        }
        var list =
                GetAllUnlockProfileDataRsp.parseFrom(
                        new byte[] {0x22, 2, 1, 100, 0x7a, 3, (byte) 0xa0, (byte) 0x8d, 6});
        assertEquals(java.util.List.of(1, 100), list.getProfilePictureListList());
        assertEquals(java.util.List.of(100000), list.getProfileFrameListList());
        assertEquals(0, list.getRetcode());
    }
}
