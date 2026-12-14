package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.achievement.Achievements;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.GetPlayerSocialDetailReqOuterClass.GetPlayerSocialDetailReq;
import emu.grasscutter.net.proto.GetPlayerSocialDetailRspOuterClass.GetPlayerSocialDetailRsp;
import emu.grasscutter.server.game.GameServer;
import emu.grasscutter.server.game.GameSession.SessionState;
import emu.grasscutter.server.packet.recv.HandlerGetPlayerSocialDetailReq;
import java.util.*;
import org.bson.Document;
import org.junit.jupiter.api.*;

class SocialDetailSnapshotTest extends QuestTestFixture {
    @BeforeEach
    void online() throws Exception {
        player.getSession().setPlayer(player);
        player.getSession().setState(SessionState.ACTIVE);
        replaceField(Player.class, player, "nickname", "Traveler");
        replaceField(Player.class, player, "signature", "Hello");
        replaceField(GameServer.class, player.server, "players", Map.of(player.getUid(), player));
    }

    private GetPlayerSocialDetailRsp query(int uid) throws Exception {
        player.packets.clear();
        var body = GetPlayerSocialDetailReq.newBuilder().setUid(uid).setParam(321).build();
        new HandlerGetPlayerSocialDetailReq().handle(player.getSession(), new byte[0], body.toByteArray());
        assertEquals(1, player.packets.size());
        var reply = GetPlayerSocialDetailRsp.parseFrom(player.packets.get(0).getData());
        assertEquals(321, reply.getParam());
        return reply;
    }

    @Test
    void inspectingMissingAchievementDataNeverCreatesRecords() throws Exception {
        var rows = store.getDatabase().getCollection("achievements");
        assertEquals(0, rows.countDocuments());
        for (int i = 0; i < 2; i++) {
            var response = query(player.getUid());
            assertEquals(0, response.getRetcode());
            assertEquals("Traveler", response.getDetailData().getNickname());
            assertEquals(0, response.getDetailData().getFinishAchievementNum());
            drain();
            assertEquals(0, rows.countDocuments());
        }
    }

    @Test
    void liveSummaryUsesTheCurrentAchievementCountAndIgnoresMissingOrTrialAvatars() throws Exception {
        replaceField(Player.class, player, "achievements",
                Achievements.of().uid(player.getUid()).finishedAchievementNum(27).build());
        var permanent = new Avatar();
        permanent.setLevel(42);
        permanent.setCostume(205901);
        var trial = new Avatar();
        trial.setTrialAvatarId(5);
        player.getAvatars().getAvatars().put(10000059, permanent);
        player.getAvatars().getAvatars().put(10000043, trial);
        var saved = Arrays.asList(10000066, 10000059, null, 10000043, 10000059, -1);
        player.setShowAvatarList(saved);
        player.setShowAvatars(true);
        var detail = query(player.getUid()).getDetailData();
        assertEquals(27, detail.getFinishAchievementNum());
        assertEquals(1, detail.getShowAvatarInfoListCount());
        var item = detail.getShowAvatarInfoList(0);
        assertEquals(10000059, item.getAvatarId());
        assertEquals(42, item.getLevel());
        assertEquals(205901, item.getCostumeId());
        assertSame(saved, player.getShowAvatarList());
    }

    @Test
    void offlineSummaryUsesOnlySavedDisplayDataWithoutLoadingTheInventory() throws Exception {
        player.getSession().setState(SessionState.INACTIVE);
        player.setShowAvatarList(List.of(10000007, 10000059, 10000043, 10000007));
        player.setShowAvatars(true);
        var avatars = store.getMapper().getCollection(Avatar.class).withDocumentClass(Document.class);
        var traveler = new Document("ownerId", player.getUid()).append("avatarId", 10000007)
                .append("level", 8).append("costume", 200701).append("trialAvatarId", 0);
        avatars.insertOne(traveler);
        avatars.insertOne(new Document("ownerId", 10123).append("avatarId", 10000059).append("level", 80));
        avatars.insertOne(new Document("ownerId", player.getUid()).append("avatarId", 10000043)
                .append("level", 44).append("trialAvatarId", 5));
        var achievements = store.getDatabase().getCollection("achievements");
        var legacy = new Document("uid", player.getUid()).append("finishedAchievementNum", 11)
                .append("achievementList", "unsupported legacy format");
        achievements.insertOne(legacy);
        var detail = player.getSocialDetail().build();
        assertEquals(11, detail.getFinishAchievementNum());
        assertEquals(1, detail.getShowAvatarInfoListCount());
        assertEquals(10000007, detail.getShowAvatarInfoList(0).getAvatarId());
        assertEquals(8, detail.getShowAvatarInfoList(0).getLevel());
        assertEquals(200701, detail.getShowAvatarInfoList(0).getCostumeId());
        drain();
        assertEquals(0, player.getAvatars().getAvatarCount());
        assertEquals(traveler, avatars.find(new Document("_id", traveler.get("_id"))).first());
        assertEquals(legacy, achievements.find().first());
        assertEquals(1, achievements.countDocuments());
    }

    @Test
    void aLegacyBlankProfileAndBadNameCardEntriesStillReply() throws Exception {
        replaceField(Player.class, player, "nickname", null);
        replaceField(Player.class, player, "signature", null);
        replaceField(Player.class, player, "birthday", null);
        var saved = Arrays.asList(210001, 0, null, 210001, -1);
        player.setShowNameCardList(saved);
        player.getNameCardList().add(210001);
        var detail = query(player.getUid()).getDetailData();
        assertEquals(player.getUid(), detail.getUid());
        assertEquals("", detail.getNickname());
        assertEquals("", detail.getSignature());
        assertEquals(List.of(210001), detail.getShowNameCardIdListList());
        assertSame(saved, player.getShowNameCardList());
    }

    @Test
    void anUnknownProfileStillRepliesWithTheCorrelationValue() throws Exception {
        var reply = query(987654);
        assertNotEquals(0, reply.getRetcode());
        assertFalse(reply.hasDetailData());
    }
}
