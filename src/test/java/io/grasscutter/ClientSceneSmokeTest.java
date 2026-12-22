package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.ResourceLoader;
import emu.grasscutter.game.activity.ActivityConfigItem;
import emu.grasscutter.game.activity.ActivityManager;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.entity.EntityMonster;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.game.props.MonsterType;
import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.net.packet.BasePacket;
import emu.grasscutter.net.packet.PacketOpcodes;
import emu.grasscutter.net.proto.AddQuestContentProgressRspOuterClass.AddQuestContentProgressRsp;
import emu.grasscutter.net.proto.AvatarAddNotifyOuterClass.AvatarAddNotify;
import emu.grasscutter.net.proto.AvatarDataNotifyOuterClass.AvatarDataNotify;
import emu.grasscutter.net.proto.AvatarEquipChangeNotifyOuterClass.AvatarEquipChangeNotify;
import emu.grasscutter.net.proto.AvatarFightPropNotifyOuterClass.AvatarFightPropNotify;
import emu.grasscutter.net.proto.AvatarPropNotifyOuterClass.AvatarPropNotify;
import emu.grasscutter.net.proto.AvatarTeamUpdateNotifyOuterClass.AvatarTeamUpdateNotify;
import emu.grasscutter.net.proto.BargainOfferPriceReqOuterClass.BargainOfferPriceReq;
import emu.grasscutter.net.proto.BargainOfferPriceRspOuterClass.BargainOfferPriceRsp;
import emu.grasscutter.net.proto.BargainStartNotifyOuterClass.BargainStartNotify;
import emu.grasscutter.net.proto.AvatarExpeditionAllDataRspOuterClass.AvatarExpeditionAllDataRsp;
import emu.grasscutter.net.proto.GetAllMailRspOuterClass.GetAllMailRsp;
import emu.grasscutter.net.proto.GetBattlePassProductRspOuterClass.GetBattlePassProductRsp;
import emu.grasscutter.net.proto.GetGachaInfoRspOuterClass.GetGachaInfoRsp;
import emu.grasscutter.net.proto.GetOnlinePlayerListRspOuterClass.GetOnlinePlayerListRsp;
import emu.grasscutter.net.proto.GetPlayerAskFriendListRspOuterClass.GetPlayerAskFriendListRsp;
import emu.grasscutter.net.proto.GetPlayerFriendListRspOuterClass.GetPlayerFriendListRsp;
import emu.grasscutter.net.proto.GetShopmallDataRspOuterClass.GetShopmallDataRsp;
import emu.grasscutter.net.proto.HomeGetOnlineStatusRspOuterClass.HomeGetOnlineStatusRsp;
import emu.grasscutter.net.proto.GetAllActivatedBargainDataRspOuterClass.GetAllActivatedBargainDataRsp;
import emu.grasscutter.net.proto.GetBargainDataRspOuterClass.GetBargainDataRsp;
import emu.grasscutter.net.proto.FurnitureCurModuleArrangeCountNotifyOuterClass.FurnitureCurModuleArrangeCountNotify;
import emu.grasscutter.net.proto.FurnitureMakeRspOuterClass.FurnitureMakeRsp;
import emu.grasscutter.net.proto.HomeComfortInfoNotifyOuterClass.HomeComfortInfoNotify;
import emu.grasscutter.net.proto.HomeMarkPointNotifyOuterClass.HomeMarkPointNotify;
import emu.grasscutter.net.proto.HomeResourceNotifyOuterClass.HomeResourceNotify;
import emu.grasscutter.net.proto.DungeonEntryInfoReqOuterClass.DungeonEntryInfoReq;
import emu.grasscutter.net.proto.DungeonEntryInfoRspOuterClass.DungeonEntryInfoRsp;
import emu.grasscutter.net.proto.GetDailyDungeonEntryInfoRspOuterClass.GetDailyDungeonEntryInfoRsp;
import emu.grasscutter.net.proto.TowerAllDataRspOuterClass.TowerAllDataRsp;
import emu.grasscutter.net.proto.GetChatEmojiCollectionRspOuterClass.GetChatEmojiCollectionRsp;
import emu.grasscutter.net.proto.PullPrivateChatReqOuterClass.PullPrivateChatReq;
import emu.grasscutter.net.proto.PullPrivateChatRspOuterClass.PullPrivateChatRsp;
import emu.grasscutter.net.proto.PullRecentChatRspOuterClass.PullRecentChatRsp;
import emu.grasscutter.net.proto.GetShopBatchReqOuterClass.GetShopBatchReq;
import emu.grasscutter.net.proto.GetShopBatchRspOuterClass.GetShopBatchRsp;
import emu.grasscutter.net.proto.GetShopReqOuterClass.GetShopReq;
import emu.grasscutter.net.proto.GetShopRspOuterClass.GetShopRsp;
import emu.grasscutter.net.proto.PlayerRechargeDataNotifyOuterClass.PlayerRechargeDataNotify;
import emu.grasscutter.net.proto.ShopOuterClass.Shop;
import emu.grasscutter.net.proto.ClientSetGameTimeReqOuterClass.ClientSetGameTimeReq;
import emu.grasscutter.net.proto.ClientSetGameTimeRspOuterClass.ClientSetGameTimeRsp;
import emu.grasscutter.net.proto.CodexDataFullNotifyOuterClass.CodexDataFullNotify;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumReqOuterClass.QueryCodexMonsterBeKilledNumReq;
import emu.grasscutter.net.proto.QueryCodexMonsterBeKilledNumRspOuterClass.QueryCodexMonsterBeKilledNumRsp;
import emu.grasscutter.net.proto.CombineDataNotifyOuterClass.CombineDataNotify;
import emu.grasscutter.net.proto.CompoundDataNotifyOuterClass.CompoundDataNotify;
import emu.grasscutter.net.proto.CookDataNotifyOuterClass.CookDataNotify;
import emu.grasscutter.net.proto.ForgeDataNotifyOuterClass.ForgeDataNotify;
import emu.grasscutter.net.proto.ForgeGetQueueDataRspOuterClass.ForgeGetQueueDataRsp;
import emu.grasscutter.net.proto.GetCompoundDataRspOuterClass.GetCompoundDataRsp;
import emu.grasscutter.net.proto.PlayerCookArgsReqOuterClass.PlayerCookArgsReq;
import emu.grasscutter.net.proto.PlayerCookArgsRspOuterClass.PlayerCookArgsRsp;
import emu.grasscutter.net.proto.PlayerCookRspOuterClass.PlayerCookRsp;
import emu.grasscutter.net.proto.PlayerCompoundMaterialRspOuterClass.PlayerCompoundMaterialRsp;
import emu.grasscutter.net.proto.TakeCompoundOutputRspOuterClass.TakeCompoundOutputRsp;
import emu.grasscutter.net.proto.ForgeStartRspOuterClass.ForgeStartRsp;
import emu.grasscutter.net.proto.ForgeQueueManipulateRspOuterClass.ForgeQueueManipulateRsp;
import emu.grasscutter.net.proto.AchievementAllDataNotifyOuterClass.AchievementAllDataNotify;
import emu.grasscutter.net.proto.ActivityInfoNotifyOuterClass.ActivityInfoNotify;
import emu.grasscutter.net.proto.ActivityScheduleInfoNotifyOuterClass.ActivityScheduleInfoNotify;
import emu.grasscutter.net.proto.GetActivityInfoRspOuterClass.GetActivityInfoRsp;
import emu.grasscutter.net.proto.PlayerInvestigationAllInfoNotifyOuterClass.PlayerInvestigationAllInfoNotify;
import emu.grasscutter.net.proto.PlayerInvestigationNotifyOuterClass.PlayerInvestigationNotify;
import emu.grasscutter.net.proto.PlayerInvestigationTargetNotifyOuterClass.PlayerInvestigationTargetNotify;
import emu.grasscutter.net.proto.TakeInvestigationRewardRspOuterClass.TakeInvestigationRewardRsp;
import emu.grasscutter.net.proto.TakeInvestigationTargetRewardRspOuterClass.TakeInvestigationTargetRewardRsp;
import emu.grasscutter.net.proto.BattlePassAllDataNotifyOuterClass.BattlePassAllDataNotify;
import emu.grasscutter.net.proto.TakeBattlePassMissionPointRspOuterClass.TakeBattlePassMissionPointRsp;
import emu.grasscutter.net.proto.Uint32PairOuterClass.Uint32Pair;
import emu.grasscutter.net.proto.PlayerHomeCompInfoNotifyOuterClass.PlayerHomeCompInfoNotify;
import emu.grasscutter.net.proto.ChangeAvatarReqOuterClass.ChangeAvatarReq;
import emu.grasscutter.net.proto.ChangeAvatarRspOuterClass.ChangeAvatarRsp;
import emu.grasscutter.net.proto.ChooseCurAvatarTeamRspOuterClass.ChooseCurAvatarTeamRsp;
import emu.grasscutter.net.proto.SetUpAvatarTeamReqOuterClass.SetUpAvatarTeamReq;
import emu.grasscutter.net.proto.SetUpAvatarTeamRspOuterClass.SetUpAvatarTeamRsp;
import emu.grasscutter.net.proto.CombatInvocationsNotifyOuterClass.CombatInvocationsNotify;
import emu.grasscutter.net.proto.CombatInvokeEntryOuterClass.CombatInvokeEntry;
import emu.grasscutter.net.proto.EntityFightPropUpdateNotifyOuterClass.EntityFightPropUpdateNotify;
import emu.grasscutter.net.proto.EntityMoveInfoOuterClass.EntityMoveInfo;
import emu.grasscutter.net.proto.EnterSceneDoneReqOuterClass.EnterSceneDoneReq;
import emu.grasscutter.net.proto.EnterScenePeerNotifyOuterClass.EnterScenePeerNotify;
import emu.grasscutter.net.proto.FinishedParentQuestNotifyOuterClass.FinishedParentQuestNotify;
import emu.grasscutter.net.proto.GetAreaExplorePointRspOuterClass.GetAreaExplorePointRsp;
import emu.grasscutter.net.proto.GetInvestigationMonsterRspOuterClass.GetInvestigationMonsterRsp;
import emu.grasscutter.net.proto.GetMapAreaRspOuterClass.GetMapAreaRsp;
import emu.grasscutter.net.proto.GetPlayerTokenReqOuterClass.GetPlayerTokenReq;
import emu.grasscutter.net.proto.GetPlayerTokenRspOuterClass.GetPlayerTokenRsp;
import emu.grasscutter.net.proto.GetPlayerSocialDetailReqOuterClass.GetPlayerSocialDetailReq;
import emu.grasscutter.net.proto.GetPlayerSocialDetailRspOuterClass.GetPlayerSocialDetailRsp;
import emu.grasscutter.net.proto.GetSceneAreaRspOuterClass.GetSceneAreaRsp;
import emu.grasscutter.net.proto.GetScenePointRspOuterClass.GetScenePointRsp;
import emu.grasscutter.net.proto.GetWidgetQuickSlotListRspOuterClass.GetWidgetQuickSlotListRsp;
import emu.grasscutter.net.proto.GivingRecordNotifyOuterClass.GivingRecordNotify;
import emu.grasscutter.net.proto.ItemGivingReqOuterClass.ItemGivingReq;
import emu.grasscutter.net.proto.ItemGivingRspOuterClass.ItemGivingRsp;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.net.proto.ItemAddHintNotifyOuterClass.ItemAddHintNotify;
import emu.grasscutter.net.proto.ItemCdGroupTimeNotifyOuterClass.ItemCdGroupTimeNotify;
import emu.grasscutter.net.proto.StoreItemChangeNotifyOuterClass.StoreItemChangeNotify;
import emu.grasscutter.net.proto.StoreItemDelNotifyOuterClass.StoreItemDelNotify;
import emu.grasscutter.net.proto.TakeMaterialDeleteReturnRspOuterClass.TakeMaterialDeleteReturnRsp;
import emu.grasscutter.net.proto.ScenePointUnlockNotifyOuterClass.ScenePointUnlockNotify;
import emu.grasscutter.net.proto.SceneTransToPointRspOuterClass.SceneTransToPointRsp;
import emu.grasscutter.net.proto.UnlockTransPointRspOuterClass.UnlockTransPointRsp;
import emu.grasscutter.net.proto.OpenStateUpdateNotifyOuterClass.OpenStateUpdateNotify;
import emu.grasscutter.net.proto.PlayerEnterSceneInfoNotifyOuterClass.PlayerEnterSceneInfoNotify;
import emu.grasscutter.net.proto.PlayerEnterSceneNotifyOuterClass.PlayerEnterSceneNotify;
import emu.grasscutter.net.proto.PlayerLoginRspOuterClass.PlayerLoginRsp;
import emu.grasscutter.net.proto.PlayerPropChangeReasonNotifyOuterClass.PlayerPropChangeReasonNotify;
import emu.grasscutter.net.proto.PlayerStoreNotifyOuterClass.PlayerStoreNotify;
import emu.grasscutter.net.proto.PlayerWorldSceneInfoListNotifyOuterClass.PlayerWorldSceneInfoListNotify;
import emu.grasscutter.net.proto.PostEnterSceneReqOuterClass.PostEnterSceneReq;
import emu.grasscutter.net.proto.QueryRegionListHttpRspOuterClass.QueryRegionListHttpRsp;
import emu.grasscutter.net.proto.QuestListNotifyOuterClass.QuestListNotify;
import emu.grasscutter.net.proto.QuestListUpdateNotifyOuterClass.QuestListUpdateNotify;
import emu.grasscutter.net.proto.ServerCondMeetQuestListUpdateNotifyOuterClass.ServerCondMeetQuestListUpdateNotify;
import emu.grasscutter.net.proto.ResinChangeNotifyOuterClass.ResinChangeNotify;
import emu.grasscutter.net.proto.SceneDataNotifyOuterClass.SceneDataNotify;
import emu.grasscutter.net.proto.SceneEntityAppearNotifyOuterClass.SceneEntityAppearNotify;
import emu.grasscutter.net.proto.SceneEntityInfoOuterClass.SceneEntityInfo;
import emu.grasscutter.net.proto.SceneInitFinishReqOuterClass.SceneInitFinishReq;
import emu.grasscutter.net.proto.ScenePlayerInfoNotifyOuterClass.ScenePlayerInfoNotify;
import emu.grasscutter.net.proto.ScenePlayerLocationNotifyOuterClass.ScenePlayerLocationNotify;
import emu.grasscutter.net.proto.SceneTeamUpdateNotifyOuterClass.SceneTeamUpdateNotify;
import emu.grasscutter.net.proto.SetOpenStateRspOuterClass.SetOpenStateRsp;
import emu.grasscutter.net.proto.UnionCmdNotifyOuterClass.UnionCmdNotify;
import emu.grasscutter.net.proto.UnionCmdOuterClass.UnionCmd;
import emu.grasscutter.net.proto.WorldPlayerLocationNotifyOuterClass.WorldPlayerLocationNotify;
import emu.grasscutter.utils.Crypto;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import kcp.highway.ChannelConfig;
import kcp.highway.KcpClient;
import kcp.highway.KcpListener;
import kcp.highway.Ukcp;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class ClientSceneSmokeTest {
    private static final String LOOPBACK = "127.0.0.1";
    private static final int DISPATCH_PORT = 18072;
    private static final int GAME_PORT = 22172;
    private static int gamePort;
    private static boolean started;

    @BeforeAll
    static void startServer() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var mongoUri = System.getenv("LUNAGC_TEST_MONGO_URI");
        assumeTrue(mongoUri != null && !mongoUri.isBlank(), "An isolated MongoDB is required");

        try (var socket = new DatagramSocket(0)) {
            gamePort = socket.getLocalPort();
        }
        var config = Grasscutter.getConfig();
        config.applyDatabaseUriOverride(mongoUri);
        var database = "lunagc72_scene_" + UUID.randomUUID().toString().replace("-", "");
        config.databaseInfo.game.collection = database;
        config.databaseInfo.server.collection = database;
        config.server.http.bindAddress = LOOPBACK;
        config.server.http.bindPort = 0;
        config.server.game.bindAddress = LOOPBACK;
        config.server.game.bindPort = gamePort;
        config.applyPublicAddressOverride(LOOPBACK);
        config.applyPublicPortOverrides(Integer.toString(DISPATCH_PORT), Integer.toString(GAME_PORT));
        config.server.game.gameOptions.newAccountIntro.enabled = false;
        // Different caps make a swap visible even though the live defaults are equal.
        var caps = config.server.game.gameOptions.inventoryLimits;
        caps.weapons = 2201;
        caps.relics = 2202;
        caps.furniture = 2203;
        caps.materials = 2204;
        Grasscutter.setRunModeOverride(Grasscutter.ServerRunMode.HYBRID);
        Grasscutter.main(new String[] {"-noconsole"});
        started = true;
        // The bundled fallback expired in 2023. Pin the same open music schedule in
        // every isolated test JVM without reading or writing a running server's files.
        ResourceLoader.awaitLoginResources();
        var music = new ActivityConfigItem();
        music.setActivityId(5072);
        music.setScheduleId(5072001);
        music.setActivityType(2202);
        music.setBeginTime(java.util.Date.from(java.time.Instant.parse("2022-04-30T16:00:00Z")));
        music.setEndTime(java.util.Date.from(java.time.Instant.parse("2999-05-01T15:59:59Z")));
        ActivityManager.installConfiguration(ActivityManager.prepareConfiguration(List.of(music)));
    }

    @AfterAll
    static void stopServer() {
        if (!started) return;
        Grasscutter.getHttpServer().getHandle().stop();
        Grasscutter.getGameServer().stop();
    }

    @Test
    void authenticatedLoopbackClientReceivesInventoryAndEntersItsScene() throws Exception {
        var account = DatabaseHelper.createAccount("scene-smoke-" + UUID.randomUUID());
        assertNotNull(account);
        var request =
                GetPlayerTokenReq.newBuilder()
                        .setAccountUid(account.getId())
                        .setAccountToken(account.generateLoginToken())
                        .setClientVersion("OSRELWin7.2.0")
                        .build();
        assertTrue(UnknownFieldSet.parseFrom(request.toByteArray()).hasField(1300));

        try (var client = new LoopbackClient(gamePort)) {
            client.send(PacketOpcodes.GetPlayerTokenReq, request.toByteArray());
            var loginToken = GetPlayerTokenRsp.parseFrom(client.receive(PacketOpcodes.GetPlayerTokenRsp));
            assertEquals(0, loginToken.getRetcode());
            assertTrue(loginToken.getUid() > 0);
            assertEquals("OSRELWin7.2.0", loginToken.getClientVersion());
            var tokenFields = UnknownFieldSet.parseFrom(loginToken.toByteArray());
            assertTrue(tokenFields.hasField(1745));
            assertTrue(tokenFields.asMap().keySet().stream().noneMatch(tag -> tag >= 50000));

            client.send(PacketOpcodes.PlayerLoginReq, new byte[0]);
            var login = PlayerLoginRsp.parseFrom(client.receive(PacketOpcodes.PlayerLoginRsp));
            assertEquals(0, login.getRetcode());

            var limits = UnknownFieldSet.parseFrom(client.receive(22609));
            assertEquals(List.of(1L), limits.getField(6).getVarintList());
            assertEquals(List.of(2201L), limits.getField(9).getVarintList());
            assertEquals(List.of(2202L), limits.getField(1).getVarintList());
            assertEquals(List.of(2203L), limits.getField(5).getVarintList());
            assertEquals(List.of(2204L), limits.getField(14).getVarintList());
            var storePayload = client.receive(PacketOpcodes.PlayerStoreNotify);
            assertTrue(UnknownFieldSet.parseFrom(storePayload).hasField(2));
            var inventory = PlayerStoreNotify.parseFrom(storePayload);
            assertEquals(List.of((long) inventory.getWeightLimit()), limits.getField(2).getVarintList());
            assertTrue(inventory.getItemListCount() > 0, "A new account has starting equipment");
            assertTrue(ItemCdGroupTimeNotify.parseFrom(client.receive(1609)).getItemCdMapMap().isEmpty());

            // The empty placed-gadget list must not erase the separate widget loadout.
            var widgets = emu.grasscutter.net.proto.AllWidgetDataNotifyOuterClass.AllWidgetDataNotify
                    .parseFrom(client.receive(1743));
            assertTrue(widgets.hasLunchBoxData());
            var gadgets = emu.grasscutter.net.proto.WidgetGadgetAllDataNotifyOuterClass.WidgetGadgetAllDataNotify
                    .parseFrom(client.receive(6583));
            assertEquals(0, gadgets.getWidgetGadgetDataCount());

            assertEquals(0, client.receive(22409).length);
            var avatarPayload = client.receive(PacketOpcodes.AvatarDataNotify);
            assertTrue(UnknownFieldSet.parseFrom(avatarPayload).hasField(6));
            var avatars = AvatarDataNotify.parseFrom(avatarPayload);
            assertEquals(0, client.receive(27330).length);
            client.receive(26932);
            assertTrue(avatars.getAvatarListCount() > 0);
            long avatarGuid = avatars.getChooseAvatarGuid();
            assertTrue(avatarGuid > 0);
            assertTrue(avatars.getAvatarListList().stream().anyMatch(a -> a.getGuid() == avatarGuid));
            assertTrue(inventory.getItemListList().stream()
                    .anyMatch(item -> item.hasEquip() && item.getEquip().hasWeapon() && item.getGuid() > 0));

            var enterPayload = client.receive(PacketOpcodes.PlayerEnterSceneNotify);
            var enterFields = UnknownFieldSet.parseFrom(enterPayload);
            assertTrue(enterFields.hasField(7));
            assertTrue(enterFields.hasField(10));
            var enter = PlayerEnterSceneNotify.parseFrom(enterPayload);
            int sceneId = (enter.getSceneId() ^ 11523) + 49379;
            int token = (enter.getEnterSceneToken() + 22665) ^ 57361;
            var open = OpenStateUpdateNotify.parseFrom(client.receive(5804));
            assertEquals(1, open.getOpenStateMapOrDefault(47, 0));
            assertEquals(0, open.getOpenStateMapOrDefault(4510, 0));
            var parents = FinishedParentQuestNotify.parseFrom(client.receive(897));
            var quests = QuestListNotify.parseFrom(client.receive(7876));
            assertTrue(parents.getParentQuestListList().stream().anyMatch(q -> q.getParentQuestId() == 350));
            assertTrue(quests.getQuestListList().stream()
                    .anyMatch(q -> q.getQuestId() == 35001 && q.getParentQuestId() == 350));
            client.receive(2810);

            client.send(533, GetPlayerSocialDetailReq.newBuilder().setUid(loginToken.getUid())
                    .setParam(77).build().toByteArray());
            var profile = GetPlayerSocialDetailRsp.parseFrom(client.receive(9233));
            assertEquals(loginToken.getUid(), profile.getDetailData().getUid());
            assertEquals(77, profile.getParam());
            client.send(PacketOpcodes.EnterSceneReadyReq, new byte[0]);
            var peer = EnterScenePeerNotify.parseFrom(client.receive(PacketOpcodes.EnterScenePeerNotify));
            client.receive(PacketOpcodes.EnterSceneReadyRsp);
            assertEquals(sceneId, peer.getDestSceneId());
            assertEquals(token, peer.getEnterSceneToken());
            var player = Grasscutter.getGameServer().getPlayerByAccountId(account.getId());
            assertNotNull(player);
            // Reproduce a saved CN heading on this disposable character before it spawns.
            player.getRotation().set(0, 316.8498840332031f, 0);

            client.send(PacketOpcodes.SceneInitFinishReq,
                    SceneInitFinishReq.newBuilder().setEnterSceneToken(token).build().toByteArray());
            var world = PlayerWorldSceneInfoListNotify.parseFrom(client.receive(29592));
            var scene = world.getInfoListList().stream()
                    .filter(info -> info.getSceneId() == sceneId).findFirst().orElseThrow();
            var dataPayload = client.receive(3377);
            var fields = UnknownFieldSet.parseFrom(dataPayload);
            var data = SceneDataNotify.parseFrom(dataPayload);
            var regions = List.of(31028, 31017, 33001, 33002, 31001);
            assertAll("7.2 scene boundaries and active tags",
                    () -> assertEquals(3, sceneId),
                    () -> assertEquals(List.of((long) sceneId), fields.getField(7).getVarintList()),
                    () -> assertTrue(fields.getField(3).getVarintList().isEmpty()),
                    () -> assertEquals(1, fields.getField(3).getLengthDelimitedList().size()),
                    () -> assertTrue(fields.hasField(11)),
                    () -> assertEquals(sceneId, data.getSceneId()),
                    () -> assertEquals(regions, enter.getLimitedRegionInfo().getLimitedRegionListList()),
                    () -> assertEquals(regions, scene.getLimitedRegionInfo().getLimitedRegionListList()),
                    () -> assertEquals(regions, data.getLimitedRegionInfo().getLimitedRegionListList()),
                    () -> assertFalse(world.getUnlockedAreaIdListList().contains(31028)),
                    () -> assertFalse(scene.getSceneTagIdListList().isEmpty()),
                    () -> assertEquals(scene.getSceneTagIdListList(), enter.getSceneTagIdListList()),
                    () -> assertEquals(scene.getSceneTagIdListList(), data.getSceneTagIdListList()));
            var scenePlayer = ScenePlayerInfoNotify.parseFrom(client.receive(29039)).getPlayerInfoList(0);
            assertEquals(loginToken.getUid(), scenePlayer.getUid());
            assertTrue(scenePlayer.getIsConnected());
            var sceneInfo = PlayerEnterSceneInfoNotify.parseFrom(client.receive(PacketOpcodes.PlayerEnterSceneInfoNotify));
            var team = SceneTeamUpdateNotify.parseFrom(client.receive(PacketOpcodes.SceneTeamUpdateNotify));
            assertEquals(token, sceneInfo.getEnterSceneToken());
            // 7.2 classifies entities from the upper five bits of each on-wire ID.
            assertEquals(1, sceneInfo.getCurAvatarEntityId() >>> 27);
            assertEquals(9, sceneInfo.getTeamEnterInfo().getTeamEntityId() >>> 27);
            assertEquals(11, sceneInfo.getMpLevelEntityInfo().getEntityId() >>> 27);
            var member = team.getSceneTeamAvatarListList().stream()
                    .filter(m -> m.getIsPlayerCurAvatar() && m.getIsOnScene())
                    .findFirst().orElseThrow();
            var roster = avatars.getAvatarTeamMapOrThrow(avatars.getCurAvatarTeamId());
            assertTrue(roster.getAvatarGuidListList().contains(member.getAvatarGuid()));
            assertEquals(avatarGuid, member.getAvatarGuid());
            assertEquals(loginToken.getUid(), member.getPlayerUid());
            assertEquals(sceneId, member.getSceneId());
            assertEquals(sceneInfo.getCurAvatarEntityId(), member.getEntityId());
            assertEquals(6, member.getWeaponEntityId() >>> 27);
            assertEquals(member.getEntityId(), member.getSceneEntityInfo().getEntityId());
            assertEquals(avatarGuid, member.getAvatarInfo().getGuid());
            assertEquals(avatarGuid, member.getSceneAvatarInfo().getGuid());
            assertEquals(avatarGuid, member.getSceneEntityInfo().getAvatar().getGuid());
            var chosen = avatars.getAvatarListList().stream()
                    .filter(a -> a.getGuid() == avatarGuid).findFirst().orElseThrow();
            assertTrue(chosen.hasExcelInfo(), "7.2 login must identify the traveler's model");
            var model = chosen.getExcelInfo();
            assertEquals(10000007, chosen.getAvatarId());
            assertEquals(701, chosen.getSkillDepotId());
            assertEquals(Map.of(100550, 1), chosen.getSkillLevelMapMap());
            assertEquals(chosen.getSkillDepotId(), member.getSceneAvatarInfo().getSkillDepotId());
            assertEquals("3359644857405034642", Long.toUnsignedString(model.getPrefabPathHash()));
            assertEquals("16695703219052983255", Long.toUnsignedString(model.getPrefabPathRemoteHash()));
            assertEquals("16225375008636309679", Long.toUnsignedString(model.getControllerPathHash()));
            assertEquals("10761479833682941080", Long.toUnsignedString(model.getControllerPathRemoteHash()));
            assertEquals("6539404732335195385", Long.toUnsignedString(model.getCombatConfigHash()));
            assertTrue(UnknownFieldSet.parseFrom(chosen.toByteArray()).hasField(26));
            assertTrue(UnknownFieldSet.parseFrom(member.getSceneAvatarInfo().toByteArray()).hasField(21));
            assertEquals(model, member.getAvatarInfo().getExcelInfo());
            assertEquals(model, member.getSceneAvatarInfo().getExcelInfo());
            assertEquals(model, member.getSceneEntityInfo().getAvatar().getExcelInfo());
            assertTrue(sceneInfo.getAvatarEnterInfoList().stream().anyMatch(a ->
                    a.getAvatarGuid() == avatarGuid && a.getAvatarEntityId() == member.getEntityId()
                            && a.getWeaponGuid() == member.getWeaponGuid()
                            && a.getWeaponEntityId() == member.getWeaponEntityId()));
            client.receive(PacketOpcodes.SceneInitFinishRsp);

            var earlyAppearances = client.buffered.remove(4469);
            client.buffered.remove(23211);
            client.send(PacketOpcodes.EnterSceneDoneReq,
                    EnterSceneDoneReq.newBuilder().setEnterSceneToken(token).build().toByteArray());
            client.receive(PacketOpcodes.EnterSceneDoneRsp);
            var worldPayload = client.receive(486);
            var worldLocation = WorldPlayerLocationNotify.parseFrom(worldPayload).getPlayerWorldLocList(0);
            var rawLocation = UnknownFieldSet.parseFrom(UnknownFieldSet.parseFrom(worldPayload)
                    .getField(4).getLengthDelimitedList().get(0));
            assertEquals(List.of((long) sceneId), rawLocation.getField(3).getVarintList());
            assertEquals(1, rawLocation.getField(13).getLengthDelimitedList().size());
            var sceneLocation = ScenePlayerLocationNotify.parseFrom(client.receive(20584));
            assertEquals(sceneId, worldLocation.getSceneId());
            assertEquals(sceneId, sceneLocation.getSceneId());
            assertEquals(loginToken.getUid(), worldLocation.getPlayerLoc().getUid());
            assertEquals(enter.getPos(), worldLocation.getPlayerLoc().getPos());
            assertEquals(worldLocation.getPlayerLoc(), sceneLocation.getPlayerLocList(0));
            var spawned = client.spawnedAvatar(member.getEntityId());
            assertTrue(UnknownFieldSet.parseFrom(spawned.toByteArray()).hasField(25));
            assertEquals(spawned.getEntityId(), spawned.getIntMotionInfo().getEntityId());
            assertEquals(Math.round(spawned.getMotionInfo().getPos().getX() * 1000),
                    spawned.getIntMotionInfo().getPos().getX());
            assertEquals(avatarGuid, spawned.getAvatar().getGuid());
            assertEquals(member.getAvatarInfo().getAvatarId(), spawned.getAvatar().getAvatarId());
            assertEquals(model, spawned.getAvatar().getExcelInfo());
            assertEquals(1, spawned.getLifeState());
            var ai = UnknownFieldSet.parseFrom(spawned.getEntityAuthorityInfo().getAiInfo().toByteArray());
            assertEquals(java.util.Set.of(8), ai.asMap().keySet());
            assertEquals(java.util.List.of(1L), ai.getField(8).getVarintList());
            var teamUpdate = AvatarTeamUpdateNotify.parseFrom(client.receive(29481));
            assertEquals(roster, teamUpdate.getAvatarTeamMapOrThrow(avatars.getCurAvatarTeamId()));
            var props = AvatarPropNotify.parseFrom(client.receive(561));
            var stats = AvatarFightPropNotify.parseFrom(client.receive(1629));
            assertEquals(avatarGuid, props.getAvatarGuid());
            assertEquals(avatarGuid, stats.getAvatarGuid());
            assertTrue(props.getPropMapOrThrow(4001) > 0);
            assertEquals(member.getAvatarInfo().getPropMapOrThrow(4001).getVal(), props.getPropMapOrThrow(4001));
            assertTrue(stats.getFightPropMapOrThrow(1010) > 0);
            assertTrue(stats.getFightPropMapOrThrow(2000) >= stats.getFightPropMapOrThrow(1010));
            var hp = EntityFightPropUpdateNotify.parseFrom(client.receive(23211));
            assertEquals(spawned.getEntityId(), hp.getEntityId());
            assertEquals(stats.getFightPropMapOrThrow(1010), hp.getFightPropMapOrThrow(1010));
            assertEquals(stats.getFightPropMapOrThrow(2000), hp.getFightPropMapOrThrow(2000));

            client.send(PacketOpcodes.PostEnterSceneReq,
                    PostEnterSceneReq.newBuilder().setEnterSceneToken(token).build().toByteArray());
            client.receive(PacketOpcodes.PostEnterSceneRsp);
            client.send(6284, new byte[] {8, 1, 0x58, 4, 0x68, (byte) 0xa0, (byte) 0x92, 2});
            var plotReply = AddQuestContentProgressRsp.parseFrom(client.receive(816));
            assertEquals(0, plotReply.getRetcode());
            assertEquals(4, plotReply.getContentType());
            client.send(29480, new byte[0]);
            var areaStates = GetMapAreaRsp.parseFrom(client.receive(25820)).getMapAreaInfoListList();
            assertTrue(areaStates.stream().anyMatch(area -> area.getMapAreaId() == 1));
            assertTrue(areaStates.stream().noneMatch(area -> area.getMapAreaId() == 200));
            client.send(8137, new byte[] {0x22, 2, 1, 7});
            assertEquals(List.of(1, 7), GetAreaExplorePointRsp.parseFrom(client.receive(9854)).getAreaIdListList());
            client.send(20353, new byte[] {0x58, 38, 0x70, 1});
            var guide = SetOpenStateRsp.parseFrom(client.receive(23367));
            assertEquals(0, guide.getRetcode());
            assertEquals(38, guide.getKey());
            assertEquals(1, guide.getValue());
            client.send(20353, new byte[] {0x58, 47, 0x70, 1});
            assertNotEquals(0, SetOpenStateRsp.parseFrom(client.receive(23367)).getRetcode());
            // Cold grid construction is asynchronous. Wait for the streaming callback, then
            // use the ordered point response to drain appearances already sent on this session.
            var streamed = new CompletableFuture<Void>();
            player.getScene().runWhenFinished(() -> streamed.complete(null));
            streamed.get(30, TimeUnit.SECONDS);
            client.send(2720, new byte[0]);
            assertEquals(sceneId, GetScenePointRsp.parseFrom(client.receive(28627)).getSceneId());
            client.send(8758, new byte[0]);
            assertEquals(sceneId, GetSceneAreaRsp.parseFrom(client.receive(4256)).getSceneId());
            client.send(20085, new byte[0]);
            client.receive(8352);
            for (int i = 0; i < 4; i++) {
                emu.grasscutter.game.quest.QuestManager.eventExecutor.submit(() -> {}).get(5, TimeUnit.SECONDS);
            }
            assertEquals(emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_FINISHED,
                    player.getQuestManager().getQuestById(35104).getState());
            assertEquals(emu.grasscutter.game.quest.enums.QuestState.QUEST_STATE_UNFINISHED,
                    player.getQuestManager().getQuestById(35100).getState());
            assertNotEquals(1, player.getOpenStates().get(4510));
            assertFalse(player.getOpenStates().containsKey(47));
            assertNotNull(player.getDailyTaskManager());
            assertTrue(player.getDailyTaskManager().getDailyTasks().isEmpty());
            assertEquals(0, player.getDailyTaskManager().getLastGenerationDate());
            assertEquals(sceneId, player.getSceneId());
            assertEquals(SceneLoadState.LOADED, player.getSceneLoadState());
            // A freshly created character is not participating in an active scene challenge.
            assertEquals(0, client.receive(3762).length);
            var resin = ResinChangeNotify.parseFrom(client.receive(24057));
            assertEquals(player.getProperty(PlayerProperty.PROP_PLAYER_RESIN), resin.getCurValue());
            assertEquals(player.getNextResinRefresh(), resin.getNextAddTimestamp());
            assertEquals(player.getResinBuyCount(), resin.getCurBuyCount());
            assertRejoinState(client, player);
            assertSceneServices(client, player);
            assertEntryVisibility(client, player, member.getEntityId(), earlyAppearances);
            assertEquals(316.8498840332031f, spawned.getMotionInfo().getRot().getY());
            assertEquals(316850, spawned.getIntMotionInfo().getRot().getY());
            // Two identical idle reports must not roll the heading back on each rejoin.
            for (int i = 0; i < 2; i++) {
                client.turnAndWait(spawned, 316.8334045410156f);
                assertEquals(316.8498840332031f, player.getRotation().getY());
            }
            // A distinct, even smaller turn ends the initial idle period.
            client.turnAndWait(spawned, 316.8388977050781f);
            assertEquals(316.8388977050781f, player.getRotation().getY());
            client.turnAndWait(spawned, 316.8334045410156f);
            assertEquals(316.8334045410156f, player.getRotation().getY());
            assertInvestigationTargets(client);
            assertInventoryUpdates(client, player);
            assertHomeStatus(client, player);
            assertDungeonAndTower(client, player);
            assertChatQueries(client, player);
            assertPublicProfileSettings(client, player);
            assertShopQueries(client, player);
            assertAdditionalQueries(client, player);
            assertSessionAndTime(client, player);
            assertCodexStatus(client, player);
            assertProgressData(client, player);
            assertActivityData(client, player);
            assertCraftingStatus(client, player);
            assertQuestItemGiving(client, player);
            assertQuestBargain(client, player);
            assertCraftingTransactions(client, player);
            var current = player.getTeamManager().getCurrentAvatarEntity();
            assertEquals(member.getEntityId(), current.getId());
            for (int state : new int[] {4, 11, 2}) {
                var step = spawned.toBuilder();
                float y = spawned.getMotionInfo().getPos().getY() + (state == 11 ? 1.4f : 0);
                step.getMotionInfoBuilder().getPosBuilder().setY(y);
                client.moveAndWait(step.build(), state);
                assertEquals(state, current.getMotionState().getNumber());
                assertEquals(spawned.getMotionInfo().getPos().getX() + 1, current.getPosition().getX(), 0.01);
                assertEquals(y, current.getPosition().getY(), 0.01);
                assertEquals(y, player.getPosition().getY(), 0.01);
            }
            assertBeachWaypoint(client, player, spawned);
            assertFirstStatue(client, player, spawned);
            assertPartyReplacement(client, player);
            assertHandbookRewards(client, player);
            var activeScene = player.getScene();
            var tick = player.getServer().tickStatus();
            System.out.printf("Scene streaming: %d blocks, %d groups, %d ms max tick, %d ms since tick%n",
                    activeScene.getLoadedBlocks().size(), activeScene.getLoadedGroups().size(),
                    tick.maxDurationMillis(), tick.ageMillis());
        }

        int dispatchPort = Grasscutter.getHttpServer().getHandle().port();
        String dispatch = "http://" + LOOPBACK + ":" + dispatchPort;
        var http = HttpClient.newHttpClient();
        var address = httpGet(http, dispatch + "/query_server_address");
        assertEquals(LOOPBACK + ":" + GAME_PORT, address);

        var regions = QueryRegionListHttpRsp.parseFrom(Base64.getDecoder().decode(
                httpGet(http, dispatch + "/query_region_list?version=OSRELWin7.2.0&platform=pc")));
        assertEquals("http://" + LOOPBACK + ":" + DISPATCH_PORT + "/query_cur_region/os_usa",
                regions.getRegionList(0).getDispatchUrl());
    }

    private static String httpGet(HttpClient http, String address) throws Exception {
        var response = http.send(
                HttpRequest.newBuilder(URI.create(address)).timeout(Duration.ofSeconds(5)).build(),
                HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        return response.body();
    }

    private static void assertEntryVisibility(
            LoopbackClient client, Player player, int self, ArrayDeque<byte[]> early) throws Exception {
        // A distance check during loading needs the player's actor to exist first.
        assertTrue(early == null || early.isEmpty(), "Scene objects arrived before EnterSceneDoneReq");
        var frames = client.buffered.getOrDefault(4469, new ArrayDeque<>());
        var seen = new HashMap<Integer, Integer>();
        for (var bytes : frames) {
            var frame = SceneEntityAppearNotify.parseFrom(bytes);
            assertTrue(frame.getEntityListCount() <= 100);
            for (var entry : frame.getEntityListList()) {
                if (seen.isEmpty()) assertEquals(self, entry.getEntityId(), "First actor must be our avatar");
                seen.merge(entry.getEntityId(), 1, Integer::sum);
            }
        }
        assertEquals(0, seen.values().stream().filter(count -> count > 1).count(),
                "Group loading and entry snapshot both announced the same entity");
        var origin = player.getPosition();
        int distant = 0, nearby = 0;
        for (var e : player.getScene().getEntities().values()) {
            if (!(e instanceof EntityMonster animal) || animal.getMetaMonster() == null
                    || animal.getMonsterData().getType() != MonsterType.MONSTER_ENV_ANIMAL) continue;
            var pos = animal.getPosition();
            var level = animal.getMetaMonster().vision_level;
            var range = Grasscutter.getConfig().server.game.visionOptions[level].visionRange;
            var distance = Math.hypot(origin.getX() - pos.getX(), origin.getZ() - pos.getZ());
            if (distance > range) distant++;
            else nearby++;
            assertEquals(distance > range ? 0 : 1, seen.getOrDefault(e.getId(), 0),
                    "Environment animal " + e.getConfigId() + " at " + distance + " m");
        }
        assertTrue(distant > 0, "The beach group must still own its distant animals");
        assertTrue(nearby > 0, "The beach group also contains a nearby animal");
    }

    private static void assertRejoinState(LoopbackClient client, Player player) throws Exception {
        // Inspect the initial notifications independent of the server's generated accessors.
        assertArrayEquals(new byte[0], client.receive(6288));
        assertArrayEquals(new byte[0], client.receive(932));
        var handbook = UnknownFieldSet.parseFrom(client.receive(5579));
        assertEquals(java.util.Set.of(11), handbook.asMap().keySet());
        assertEquals(emu.grasscutter.data.GameData.getBeyondHandbookDataMap().size(),
                handbook.getField(11).getLengthDelimitedList().size());
        assertEquals(78, emu.grasscutter.data.GameData.getWorldWatcherDataMap().values().stream()
                .filter(row -> !row.getQuestIds().isEmpty()).count());
        var book = UnknownFieldSet.parseFrom(client.receive(7274));
        assertArrayEquals(new byte[] {8}, book.getField(9).getLengthDelimitedList().get(0).toByteArray());
        assertArrayEquals(new byte[] {0x4a, 0}, client.receive(25838));

        client.send(2330, QueryPathProtocolTest.beachBox());
        client.send(2280, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(22036));
        client.send(9469, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(6381));
        assertArrayEquals(new byte[0], client.receive(7240));
        client.send(3486, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(9029));
        client.send(7253, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(29292));
        client.send(5863, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(23086));
        // The captured monster ID supplies no proof of submersion, even if present locally.
        var target = player.getScene().getEntityById(0x10000021);
        client.send(1724, new byte[] {0x20, (byte) 0xa1, (byte) 0x80, (byte) 0x80, (byte) 0x80, 1});
        var reply = UnknownFieldSet.parseFrom(client.receive(21549));
        assertEquals(List.of(0x10000021L), reply.getField(10).getVarintList());
        assertNotEquals(0L, reply.getField(4).getVarintList().get(0).longValue());
        assertSame(target, player.getScene().getEntityById(0x10000021));
        assertTrue(player.getTeamManager().getCurrentAvatarEntity().isAlive());
        // Replay the late navigation timers directly instead of sleeping for thirty minutes.
        client.send(6151, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(6112));
        client.send(2343, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(2359));
    }

    private static void assertSceneServices(LoopbackClient client, Player player) throws Exception {
        // These are the payloads sent by the client on entering the initial scene.
        client.send(2375, new byte[] {0x60, 3});
        assertArrayEquals(new byte[0], client.receive(2340));
        var query = QueryPathProtocolTest.beachQuery();
        client.send(2302, query);
        var route = UnknownFieldSet.parseFrom(client.receive(2377));
        assertEquals(List.of(605L), route.getField(8).getVarintList());
        assertEquals(List.of(1L), route.getField(13).getVarintList());
        assertEquals(2, route.getField(4).getLengthDelimitedList().size());
        client.send(2302, java.util.Arrays.copyOf(query, 22)); // Through source_pos, no destinations.
        var noTarget = UnknownFieldSet.parseFrom(client.receive(2377));
        assertEquals(List.of(605L), noTarget.getField(8).getVarintList());
        assertEquals(List.of(6002L), noTarget.getField(15).getVarintList());
        assertFalse(noTarget.hasField(4));
        client.send(6191, new byte[] {0x20, 3});
        assertArrayEquals(new byte[0], client.receive(6179));
        client.send(29966, new byte[0]);
        var region = UnknownFieldSet.parseFrom(client.receive(28985));
        assertEquals(List.of((long) player.getUid()), region.getField(5).getVarintList());
        client.send(2375, new byte[] {0x60, 8});
        var mismatch = UnknownFieldSet.parseFrom(client.receive(2340));
        assertEquals(List.of(505L), mismatch.getField(3).getVarintList());
        assertEquals(3, player.getSceneId());
        client.send(23200, new byte[] {120, 0, 72, 7});
        var missing = UnknownFieldSet.parseFrom(client.receive(25915));
        assertEquals(List.of(801L), missing.getField(13).getVarintList());
        assertEquals(List.of(7L), missing.getField(15).getVarintList());
    }

    private static void assertHandbookRewards(LoopbackClient client, Player player) throws Exception {
        var all = PlayerInvestigationAllInfoNotify.parseFrom(client.receive(507));
        assertEquals(all.getInvestigationTargetListList(), PlayerInvestigationTargetNotify
                .parseFrom(client.receive(24668)).getInvestigationTargetListList());
        assertEquals(all.getInvestigationListList(), PlayerInvestigationNotify
                .parseFrom(client.receive(27147)).getInvestigationListList());

        // Use actual reward definitions in the disposable world only. The requests do not
        // depend on the generated writers. Target 60001 is field 15, chapter 10001 is field 3.
        byte[] target = {0x78, (byte) 0xe1, (byte) 0xd4, 3};
        byte[] chapter = {0x18, (byte) 0x91, 0x4e};
        int mora = player.getMora(), gems = player.getPrimogems();
        var progress = player.getPlayerProgress().getInvestigation();
        player.getOpenStates().put(1100, 0);
        client.send(29063, target);
        var locked = TakeInvestigationTargetRewardRsp.parseFrom(client.receive(21430));
        assertEquals(60001, locked.getQuestId());
        assertNotEquals(0, locked.getRetcode());
        assertEquals(0, progress.getTargetRewardState(60001));
        assertEquals(mora, player.getMora());

        player.getOpenStates().put(1100, 1);
        player.getOpenStates().put(1101, 1);
        for (int id : List.of(60001, 60002, 60003, 60004)) {
            var definition = emu.grasscutter.data.GameData.getInvestigationTargetDataMap().get(id);
            assertEquals(10001, definition.getInvestigationId());
            progress.raise(id, definition.getProgress(), definition.getProgress());
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            client.send(29063, target);
            var claimed = TakeInvestigationTargetRewardRsp.parseFrom(client.receive(21430));
            assertEquals(60001, claimed.getQuestId());
            assertEquals(attempt == 0, claimed.getRetcode() == 0);
            assertEquals(2, progress.getTargetRewardState(60001));
            assertEquals(mora + 5000, player.getMora());
        }
        for (int attempt = 0; attempt < 2; attempt++) {
            client.send(9056, chapter);
            var claimed = TakeInvestigationRewardRsp.parseFrom(client.receive(21327));
            assertEquals(10001, claimed.getId());
            assertEquals(attempt == 0, claimed.getRetcode() == 0);
            assertEquals(2, progress.getChapterRewardState(10001));
            assertEquals(mora + 15000, player.getMora());
            assertEquals(gems + 50, player.getPrimogems());
        }
    }

    private static void assertInvestigationTargets(LoopbackClient client) throws Exception {
        // City 1 is requested on initial entry, before the player opens the handbook.
        client.send(29386, new byte[] {0x6a, 1, 1});
        var reply = GetInvestigationMonsterRsp.parseFrom(client.receive(22631));
        assertEquals(0, reply.getRetcode());
        assertFalse(reply.getIsForMark());
        var rows = reply.getMonsterListList();
        assertEquals(rows.size(), rows.stream().map(row -> row.getId()).distinct().count());
        assertTrue(rows.stream().allMatch(row -> row.getCityId() == 1));
        var second = rows.stream().filter(row -> row.getId() == 2).findFirst().orElseThrow();
        var detail = second.getInvestigationMonsterDetailList(0);
        assertEquals(133004369, detail.getMonsterConfig().getGroupId());
        assertEquals(22010201, detail.getMonsterConfig().getMonsterId());
        assertTrue(detail.hasPos());
        // City 1 also lists targets that only have actual group scripts in scenes 5 and 6.
        var drake = rows.stream().filter(row -> row.getId() == 38).findFirst().orElseThrow()
                .getInvestigationMonsterDetailList(0);
        assertEquals(5, drake.getMonsterConfig().getSceneId());
        assertEquals(155005321, drake.getMonsterConfig().getGroupId());
        assertEquals(26050601, drake.getMonsterConfig().getMonsterId());
        var chasm = rows.stream().filter(row -> row.getId() == 40).findFirst().orElseThrow()
                .getInvestigationMonsterDetailList(0);
        assertEquals(6, chasm.getMonsterConfig().getSceneId());
        assertEquals(166001112, chasm.getMonsterConfig().getGroupId());
        assertTrue(chasm.hasPos());
        var locked = rows.stream().filter(row -> row.getId() == 9).findFirst().orElseThrow();
        assertEquals(1, locked.getLockStateValue());
        assertEquals(0, locked.getInvestigationMonsterDetailListCount());
        client.send(29386, new byte[] {0x6a, 2, 1, 1, 0x20, 1});
        var marked = GetInvestigationMonsterRsp.parseFrom(client.receive(22631));
        assertTrue(marked.getIsForMark());
        assertEquals(rows, marked.getMonsterListList());
        long locations = rows.stream().filter(row -> row.getInvestigationMonsterDetailListCount() > 0).count();
        long gated = rows.stream().filter(row -> row.getLockStateValue() == 1).count();
        System.out.printf("Investigation targets: %d total, %d located, %d locked%n", rows.size(), locations, gated);
    }

    private static void assertInventoryUpdates(LoopbackClient client, Player player) throws Exception {
        var bag = player.getInventory();
        int itemId = 100001;
        int size = bag.getItems().size();
        client.send(6949, new byte[0]);
        var quick = GetWidgetQuickSlotListRsp.parseFrom(client.receive(9610));
        assertEquals(0, quick.getRetcode());
        assertTrue(quick.getMaterialIdListList().isEmpty());
        client.send(5678, new byte[0]);
        assertEquals(0, TakeMaterialDeleteReturnRsp.parseFrom(client.receive(3007)).getRetcode());
        client.send(5678, new byte[] {8, 99});
        assertNotEquals(0, TakeMaterialDeleteReturnRsp.parseFrom(client.receive(3007)).getRetcode());
        assertEquals(size, bag.getItems().size());
        assertEquals(0, bag.getItemCountById(itemId));

        // The replies above separate any initial grants from the changes below.
        for (int code : new int[] {7608, 5662, 24980}) client.buffered.remove(code);
        assertTrue(bag.addItem(itemId, 2, ActionReason.Gather));
        long guid = bag.getItemById(itemId).getGuid();
        assertTrue(guid > 0);
        var created = StoreItemChangeNotify.parseFrom(client.receive(7608));
        assertEquals(1, created.getStoreTypeValue());
        assertEquals(1, created.getItemListCount());
        assertEquals(guid, created.getItemList(0).getGuid());
        assertEquals(itemId, created.getItemList(0).getItemId());
        assertEquals(2, created.getItemList(0).getMaterial().getCount());
        var hint = ItemAddHintNotify.parseFrom(client.receive(5662));
        assertEquals(ActionReason.Gather.getValue(), hint.getReason());
        assertEquals(itemId, hint.getItemList(0).getItemId());
        assertEquals(2, hint.getItemList(0).getCount());
        assertTrue(bag.removeItemById(itemId, 1));
        var changed = StoreItemChangeNotify.parseFrom(client.receive(7608)).getItemList(0);
        assertEquals(guid, changed.getGuid());
        assertEquals(1, changed.getMaterial().getCount());
        assertTrue(bag.removeItemById(itemId, 1));
        var deleted = StoreItemDelNotify.parseFrom(client.receive(24980));
        assertEquals(1, deleted.getStoreTypeValue());
        assertEquals(List.of(guid), deleted.getGuidListList());
        assertNull(bag.getItemByGuid(guid));
        assertEquals(size, bag.getItems().size());
    }

    private static void assertActivityData(LoopbackClient client, Player player) throws Exception {
        var schedules = ActivityScheduleInfoNotify.parseFrom(client.receive(23766));
        var music = schedules.getActivityScheduleListList().stream()
                .filter(entry -> entry.getActivityId() == 5072).findFirst().orElseThrow();
        assertTrue(music.getIsOpen());
        assertEquals(5072001, music.getScheduleId());
        assertEquals(Integer.MAX_VALUE, music.getEndTime());
        var info = ActivityInfoNotify.parseFrom(client.receive(3191)).getActivityInfo();
        assertEquals(music.getActivityId(), info.getActivityId());
        assertEquals(music.getScheduleId(), info.getScheduleId());
        assertEquals(music.getBeginTime(), info.getBeginTime());
        assertEquals(music.getEndTime(), info.getEndTime());
        assertEquals(2202, info.getActivityType());
        assertTrue(info.hasMusicGameInfo());
        var data = player.getActivityManager().getPlayerActivityDataMap().get(5072);
        var saved = data.getDetail();
        var stamp = data.getSaveStamp();
        // Ask for 5072 twice in a single packed field. Only one detail should be returned.
        client.send(22947, new byte[] {42, 4, (byte) 0xd0, 39, (byte) 0xd0, 39});
        var response = GetActivityInfoRsp.parseFrom(client.receive(26746));
        assertEquals(0, response.getRetcode());
        assertEquals(java.util.List.of(info), response.getActivityInfoListList());
        assertEquals(saved, data.getDetail());
        assertEquals(stamp, data.getSaveStamp());
    }

    private static void assertProgressData(LoopbackClient client, Player player) throws Exception {
        var achievements = AchievementAllDataNotify.parseFrom(client.receive(4164));
        var definitions = emu.grasscutter.data.GameData.getAchievementDataMap();
        var visible = new java.util.HashSet<Integer>();
        for (var row : achievements.getAchievementListList()) {
            assertTrue(visible.add(row.getId()));
            assertTrue(definitions.get(row.getId()).isUsed());
            assertTrue(row.getCurProgress() >= 0);
        }
        assertFalse(visible.isEmpty());
        assertEquals(definitions.values().stream().filter(a -> a.isUsed()).count(), visible.size());
        var pass = BattlePassAllDataNotify.parseFrom(client.receive(8477));
        assertTrue(pass.getHaveCurSchedule());
        assertEquals(emu.grasscutter.data.excels.BattlePassScheduleData.currentId(),
                pass.getCurSchedule().getScheduleId());
        assertTrue(pass.getCurSchedule().getCurCycle().getBeginTime()
                < pass.getCurSchedule().getCurCycle().getEndTime());
        var missions = emu.grasscutter.data.GameData.getBattlePassMissionDataMap();
        assertEquals(missions.values().stream().filter(m -> m.isValidRefreshType()).count(),
                pass.getMissionListCount());
        int points = player.getBattlePassManager().getCyclePoints();
        client.send(4994, new byte[] {122, 1, 0});
        assertEquals(0, TakeBattlePassMissionPointRsp.parseFrom(client.receive(21012)).getMissionIdListCount());
        assertEquals(points, player.getBattlePassManager().getCyclePoints());
    }

    private static void assertCraftingTransactions(LoopbackClient client, Player player) throws Exception {
        // All materials and clock adjustments belong to this disposable database only.
        var inventory = player.getInventory();
        int cooked = inventory.getItemCountById(108012);
        int vegetable = inventory.getItemCountById(100011);
        int meat = inventory.getItemCountById(100064);
        assertTrue(inventory.addItem(100011, 1));
        assertTrue(inventory.addItem(100064, 1));
        // Quality 2, recipe 1001, one cook. Keep the request independent of the local writer.
        client.send(7106, new byte[] {32, 2, 64, (byte) 0xe9, 7, 96, 1});
        var dish = PlayerCookRsp.parseFrom(client.receive(8867));
        assertEquals(0, dish.getRetcode());
        assertEquals(1, dish.getCookCount());
        assertEquals(2, dish.getQteQuality());
        assertEquals(1001, dish.getRecipeData().getRecipeId());
        assertEquals(108012, dish.getItemList(0).getItemId());
        assertEquals(cooked + 1, inventory.getItemCountById(108012));
        assertEquals(vegetable, inventory.getItemCountById(100011));
        assertEquals(meat, inventory.getItemCountById(100064));

        int wheat = inventory.getItemCountById(100017);
        int flour = inventory.getItemCountById(110001);
        assertTrue(inventory.addItem(100017, 1));
        client.send(22579, new byte[] {64, 1, 112, (byte) 0xe9, 7});
        var compound = PlayerCompoundMaterialRsp.parseFrom(client.receive(1895));
        assertEquals(0, compound.getRetcode());
        assertEquals(1001, compound.getCompoundQueData().getCompoundId());
        assertEquals(1, compound.getCompoundQueData().getWaitCount());
        assertEquals(wheat, inventory.getItemCountById(100017));
        synchronized (player.getCookingCompoundManager()) {
            var queues = player.getActiveCookCompounds();
            queues.put(1001, queues.get(1001).copyWithBoost(60, emu.grasscutter.utils.Utils.getCurrentSeconds()));
        }
        var claim = new byte[] {104, (byte) 0xe9, 7};
        client.send(1715, claim);
        var output = TakeCompoundOutputRsp.parseFrom(client.receive(8528));
        assertEquals(0, output.getRetcode());
        assertEquals(110001, output.getItemList(0).getItemId());
        assertEquals(flour + 1, inventory.getItemCountById(110001));
        client.send(1715, claim);
        assertNotEquals(0, TakeCompoundOutputRsp.parseFrom(client.receive(8528)).getRetcode());
        assertEquals(flour + 1, inventory.getItemCountById(110001));

        if (player.getLevel() < 2) player.setProperty(PlayerProperty.PROP_PLAYER_LEVEL, 2);
        player.setMora(1000);
        player.setForgePoints(300000);
        int iron = inventory.getItemCountById(101001);
        int crystals = inventory.getItemCountById(104011);
        assertTrue(inventory.addItem(101001, 2));
        // Forge 11001 consumes two iron and five mora for one enhancement ore.
        client.send(5943, new byte[] {8, 1, 40, (byte) 0xf9, 0x55});
        assertEquals(0, ForgeStartRsp.parseFrom(client.receive(1759)).getRetcode());
        assertEquals(iron, inventory.getItemCountById(101001));
        assertEquals(995, player.getMora());
        synchronized (player.getForgingManager()) {
            assertEquals(1, player.getActiveForges().size());
            var job = player.getActiveForges().get(0);
            job.setStartTime(job.getStartTime() - job.getForgeTime());
        }
        client.send(2494, new byte[] {96, 1});
        var forged = ForgeQueueManipulateRsp.parseFrom(client.receive(3772));
        assertEquals(0, forged.getRetcode());
        assertEquals(104011, forged.getOutputItemList(0).getItemId());
        assertEquals(crystals + 1, inventory.getItemCountById(104011));
        client.send(2494, new byte[] {96, 1});
        assertNotEquals(0, ForgeQueueManipulateRsp.parseFrom(client.receive(3772)).getRetcode());
        assertEquals(crystals + 1, inventory.getItemCountById(104011));
    }

    private static void assertCraftingStatus(LoopbackClient client, Player player) throws Exception {
        var combine = CombineDataNotify.parseFrom(client.receive(24832));
        assertEquals(player.getUnlockedCombines(), new java.util.HashSet<>(combine.getCombineIdListList()));
        var compounds = CompoundDataNotify.parseFrom(client.receive(23233));
        assertTrue(compounds.getUnlockCompoundListCount() > 0);
        client.send(29739, new byte[0]);
        var current = GetCompoundDataRsp.parseFrom(client.receive(23550));
        assertEquals(0, current.getRetcode());
        assertEquals(compounds.getUnlockCompoundListList(), current.getUnlockCompoundListList());
        assertEquals(compounds.getCompoundQueDataListList(), current.getCompoundQueDataListList());
        var forge = ForgeDataNotify.parseFrom(client.receive(27588));
        assertEquals(1, forge.getMaxQueueNum());
        client.send(1147, new byte[0]);
        var status = ForgeGetQueueDataRsp.parseFrom(client.receive(3970));
        assertEquals(0, status.getRetcode());
        assertEquals(forge.getMaxQueueNum(), status.getMaxQueueNum());
        assertEquals(forge.getForgeQueueMapMap(), status.getForgeQueueMapMap());
        var cooking = CookDataNotify.parseFrom(client.receive(3732));
        assertTrue(cooking.getRecipeDataListCount() > 0);
        var recipes = emu.grasscutter.data.GameData.getCookRecipeDataMap();
        var recipe = cooking.getRecipeDataListList().stream()
                .map(row -> recipes.get(row.getRecipeId()))
                .filter(row -> row != null && row.getQteParam() != null && !row.getQteParam().isBlank())
                .findFirst().orElseThrow();
        client.send(3024, PlayerCookArgsReq.newBuilder().setRecipeId(recipe.getId()).build().toByteArray());
        var args = PlayerCookArgsRsp.parseFrom(client.receive(6026));
        assertEquals(0, args.getRetcode());
        assertEquals(Float.parseFloat(recipe.getQteParam().split(",", 2)[0]), args.getQteRangeRatio());
        assertTrue(Float.isFinite(args.getQteRangeRatio()));
    }

    private static void assertCodexStatus(LoopbackClient client, Player player) throws Exception {
        var full = CodexDataFullNotify.parseFrom(client.receive(26852));
        assertEquals(8, full.getTypeDataListCount());
        for (var data : full.getTypeDataListList())
            assertEquals(data.getCodexIdListCount(), data.getHaveViewedListCount());
        client.send(2690, new byte[0]);
        assertEquals(0, QueryCodexMonsterBeKilledNumRsp.parseFrom(client.receive(23251)).getCodexIdListCount());

        var animals = emu.grasscutter.data.GameData.getCodexAnimalDataMap().values();
        var byType = new java.util.HashMap<String, Integer>();
        for (var animal : animals) {
            if (!animal.isRetired() && animal.getCountType() != null)
                byType.putIfAbsent(animal.getCountType().name(), animal.getId());
        }
        int kill = byType.get("CODEX_COUNT_TYPE_KILL");
        int capture = byType.get("CODEX_COUNT_TYPE_CAPTURE");
        int fish = byType.get("CODEX_COUNT_TYPE_FISH");
        var saved = player.getCodex().animalSnapshot();
        var data = player.getCodex().getUnlockedAnimal();
        try {
            data.put(kill, 3);
            data.put(capture, 4);
            data.put(fish, 5);
            var req = QueryCodexMonsterBeKilledNumReq.newBuilder()
                    .addAllCodexIdList(java.util.List.of(fish, 0, capture, kill, capture)).build();
            client.send(2690, req.toByteArray());
            var result = QueryCodexMonsterBeKilledNumRsp.parseFrom(client.receive(23251));
            assertEquals(java.util.List.of(fish, capture, kill, capture), result.getCodexIdListList());
            assertEquals(java.util.List.of(5, 0, 3, 0), result.getBeKilledNumListList());
            assertEquals(java.util.List.of(0, 4, 0, 4), result.getBeCapturedNumListList());
        } finally {
            data.clear();
            data.putAll(saved);
        }
    }

    private static void assertSessionAndTime(LoopbackClient client, Player player) throws Exception {
        var world = player.getWorld();
        boolean initialLock = world.isTimeLocked();
        int storyLock = player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED);
        client.send(1419, new byte[] {8, 1});
        client.send(4743, new byte[] {96, 1});
        client.send(792, ClientSetGameTimeReq.newBuilder().setGameTime(1500)
                .setClientGameTime(45).setIsForceSet(true).build().toByteArray());
        var result = ClientSetGameTimeRsp.parseFrom(client.receive(3517));
        assertEquals(emu.grasscutter.net.proto.RetcodeOuterClass.Retcode.RET_PLAYER_TIME_LOCKED_VALUE,
                result.getRetcode());
        assertEquals(45, result.getClientGameTime());
        assertEquals(1, player.getSession().getInputType().getNumber());
        assertEquals(storyLock, player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED));
        client.send(4743, new byte[0]);
        for (int[] pair : new int[][] {{346, 29016}, {4610, 20945}, {29625, 20976}}) {
            client.send(pair[0], new byte[0]);
            assertEquals(0, client.receive(pair[1]).length);
        }
        assertEquals(initialLock, world.isTimeLocked());
        assertEquals(storyLock, player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED));
    }

    private static void assertShopQueries(LoopbackClient client, Player player) throws Exception {
        var gson = new com.google.gson.Gson();
        String limits = gson.toJson(player.getShopLimit());
        int mora = player.getInventory().getItemCountById(202);
        var types = java.util.List.of(1001, 900, 902, 903, 100000);
        client.receive(2678);
        client.buffered.remove(2678);
        client.send(24181, GetShopBatchReq.newBuilder().addAllShopTypeList(types)
                .addShopTypeList(1001).build().toByteArray());
        var tiers = PlayerRechargeDataNotify.parseFrom(client.receive(2678));
        assertEquals(emu.grasscutter.game.shop.FreeStore.PRODUCT_PRICE_TIER_VERSION,
                tiers.getProductPriceTierVersion());
        for (var tier : tiers.getProductPriceTierListList()) {
            assertFalse(tier.getProductId().isBlank());
            assertFalse(tier.getPriceTier().isBlank());
        }
        var batch = GetShopBatchRsp.parseFrom(client.receive(26236));
        assertEquals(0, batch.getRetcode());
        assertEquals(types, batch.getShopListList().stream().map(Shop::getShopType).toList());
        assertTrue(batch.getShopList(0).getGoodsListCount() > 0);
        boolean priced = false;
        for (var shop : batch.getShopListList()) {
            assertTrue(UnknownFieldSet.parseFrom(shop.toByteArray()).asMap().keySet().stream()
                    .allMatch(tag -> tag < 50000));
            for (var good : shop.getGoodsListList()) {
                assertTrue(good.getGoodsId() > 0 && good.getGoodsItem().getItemId() > 0);
                var wire = UnknownFieldSet.parseFrom(good.toByteArray());
                assertTrue(wire.asMap().keySet().stream().allMatch(tag -> tag < 50000));
                var seen = new java.util.HashSet<Integer>();
                for (var cost : good.getCostItemListList()) {
                    assertTrue(seen.add(cost.getItemId()));
                    assertTrue(cost.getItemId() > 0 && cost.getCount() > 0);
                    priced = true;
                }
            }
        }
        assertTrue(priced);
        client.send(8825, GetShopReq.newBuilder().setShopType(1001).build().toByteArray());
        assertEquals(tiers, PlayerRechargeDataNotify.parseFrom(client.receive(2678)));
        assertEquals(batch.getShopList(0), GetShopRsp.parseFrom(client.receive(6040)).getShop());
        assertEquals(limits, gson.toJson(player.getShopLimit()));
        assertEquals(mora, player.getInventory().getItemCountById(202));
    }

    private static void assertPublicProfileSettings(LoopbackClient client, Player player) throws Exception {
        // Fresh accounts own 210001. Check the wire numbers without a generated request schema.
        client.send(812, new byte[0]);
        var cards = UnknownFieldSet.parseFrom(client.receive(3306));
        byte[] owned = {-47, -24, 12};
        assertArrayEquals(owned, cards.getField(6).getLengthDelimitedList().get(0).toByteArray());
        client.send(3230, new byte[] {88, -46, -24, 12});
        var locked = UnknownFieldSet.parseFrom(client.receive(5735));
        assertEquals(List.of(7014L), locked.getField(3).getVarintList());
        assertEquals(210001, player.getNameCardId());
        client.send(3230, new byte[] {88, -47, -24, 12});
        var selected = UnknownFieldSet.parseFrom(client.receive(5735));
        assertEquals(List.of(210001L), selected.getField(12).getVarintList());
        client.send(28628, new byte[] {122, 3, -47, -24, 12});
        var display = UnknownFieldSet.parseFrom(client.receive(21097));
        assertArrayEquals(owned, display.getField(8).getLengthDelimitedList().get(0).toByteArray());
        client.send(28628, new byte[] {122, 3, -46, -24, 12});
        var invalid = UnknownFieldSet.parseFrom(client.receive(21097));
        assertEquals(List.of(7014L), invalid.getField(7).getVarintList());
        assertEquals(List.of(210001), player.getShowNameCardList());
        client.send(533, GetPlayerSocialDetailReq.newBuilder().setUid(player.getUid()).build().toByteArray());
        var summary = GetPlayerSocialDetailRsp.parseFrom(client.receive(9233)).getDetailData();
        assertEquals(List.of(210001), summary.getShowNameCardIdListList());
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        assertEquals(List.of(210001), DatabaseHelper.getPlayerByUid(player.getUid()).getShowNameCardList());
        client.send(21907, new byte[0]);
        var cosmetics = UnknownFieldSet.parseFrom(client.receive(27386));
        assertEquals(Set.of(5, 14), cosmetics.asMap().keySet());
        var frames = cosmetics.getField(5).getLengthDelimitedList().get(0).newCodedInput();
        assertEquals(100000, frames.readUInt32());
        assertTrue(frames.isAtEnd());
    }

    /** Send literal 7.2 requests through KCP. Reading a catalog never claims the items. */
    private static void assertAdditionalQueries(LoopbackClient client, Player player) throws Exception {
        // Ask specifically for the collected folder so an empty response cannot pass.
        client.send(3607, new byte[] {0x30, 1});
        var folder = GetAllMailRsp.parseFrom(client.receive(204));
        assertEquals(0, folder.getRetcode());
        assertTrue(folder.getIsCollected());
        client.send(1684, new byte[0]);
        assertEquals(0, GetPlayerFriendListRsp.parseFrom(client.receive(29281)).getRetcode());
        client.send(21795, new byte[0]);
        assertEquals(0, GetPlayerAskFriendListRsp.parseFrom(client.receive(6971)).getRetcode());
        client.send(22361, new byte[0]);
        var online = GetOnlinePlayerListRsp.parseFrom(client.receive(24184));
        assertEquals(0, online.getRetcode());
        assertTrue(online.getPlayerInfoListList().stream().noneMatch(p -> p.getUid() == player.getUid()));
        client.send(8434, new byte[0]);
        var expeditions = AvatarExpeditionAllDataRsp.parseFrom(client.receive(25536));
        assertEquals(0, expeditions.getRetcode());
        assertEquals(player.getExpeditionLimit(), expeditions.getExpeditionCountLimit());
        assertEquals(emu.grasscutter.game.expedition.ExpeditionCatalog.openIds(player),
                expeditions.getOpenExpeditionListList());
        client.send(3385, new byte[0]);
        var home = HomeGetOnlineStatusRsp.parseFrom(client.receive(28241));
        assertEquals(0, home.getRetcode());
        assertEquals(0, home.getPlayerInfoListCount());
        client.send(1481, new byte[0]);
        assertEquals(0, GetGachaInfoRsp.parseFrom(client.receive(1508)).getRetcode());
        client.send(27698, new byte[] {0x38, 1, 0x60, (byte) 0xf0, (byte) 0x9c, 6});
        var mall = GetShopmallDataRsp.parseFrom(client.receive(23106));
        assertEquals(0, mall.getRetcode());
        assertEquals(102000, mall.getShopType());
        assertEquals(1, mall.getParam());
        // Unavailable product type. Make sure errors are returned on the product response route.
        client.send(21283, new byte[] {0x60, 127});
        var product = GetBattlePassProductRsp.parseFrom(client.receive(20634));
        assertNotEquals(0, product.getRetcode());
        assertEquals(127, product.getPlayType());
        assertTrue(product.getProductId().isEmpty());
    }

    private static void assertChatQueries(LoopbackClient client, Player player) throws Exception {
        var emoji = GetChatEmojiCollectionRsp.parseFrom(client.receive(9375));
        assertTrue(emoji.hasChatEmojiCollectionData());
        client.buffered.remove(9375);
        client.send(27745, new byte[0]);
        assertEquals(emoji, GetChatEmojiCollectionRsp.parseFrom(client.receive(9375)));
        client.send(1556, new byte[] {104, 20});
        var recent = PullRecentChatRsp.parseFrom(client.receive(25574));
        assertEquals(0, recent.getRetcode());
        assertTrue(recent.getChatInfoCount() <= 1);
        client.send(1556, new byte[] {104, 20});
        assertEquals(recent, PullRecentChatRsp.parseFrom(client.receive(25574)));
        int console = emu.grasscutter.GameConstants.SERVER_CONSOLE_UID;
        client.send(6368, new byte[] {58, 1, 99, 72, -2, -1, -1, -1, 15});
        var social = UnknownFieldSet.parseFrom(client.receive(24893));
        assertEquals(4294967294L, social.getField(13).getVarintList().get(0));
        var info = UnknownFieldSet.parseFrom(social.getField(8).getLengthDelimitedList().get(0));
        assertEquals(console, info.getField(1).getVarintList().get(0).intValue());
        assertEquals(Grasscutter.getConfig().server.game.serverAccount.nickName,
                info.getField(4).getLengthDelimitedList().get(0).toStringUtf8());
        client.send(9281, PullPrivateChatReq.newBuilder().setTargetUid(console).setPullNum(1).build().toByteArray());
        var latest = PullPrivateChatRsp.parseFrom(client.receive(29757));
        assertEquals(recent.getChatInfoList(), latest.getChatInfoList());
        for (var message : latest.getChatInfoList()) {
            assertEquals(player.getUid(), message.getToUid());
            assertEquals(console, message.getUid());
            assertTrue(message.getSequence() > 0);
        }
    }

    private static void assertDungeonAndTower(LoopbackClient client, Player player) throws Exception {
        var gson = new com.google.gson.Gson();
        String before = gson.toJson(player.getTowerData());
        int used = player.getWeeklyBossChestNum();
        client.send(22477, new byte[0]);
        var tower = TowerAllDataRsp.parseFrom(client.receive(5207));
        var system = player.getServer().getTowerSystem();
        assertEquals(0, tower.getRetcode());
        assertEquals(system.getCurrentTowerScheduleData().getId(), tower.getTowerScheduleId());
        assertEquals(new java.util.HashSet<>(system.getScheduleFloors()), tower.getFloorOpenTimeMapMap().keySet());
        assertTrue(tower.getNextScheduleChangeTime() > tower.getScheduleStartTime());
        assertTrue(tower.getSkipFloorGrantedRewardItemMapMap().isEmpty());
        assertEquals(before, gson.toJson(player.getTowerData()));

        // Login already includes the handbook. Explicit refresh and the two portal forms must
        // agree on the current rotations, without spending a weekly discount or unlocking points.
        client.receive(27460);
        client.buffered.remove(27460);
        client.send(6912, new byte[] {48, 3});
        var book = GetDailyDungeonEntryInfoRsp.parseFrom(client.receive(27460));
        assertEquals(0, book.getRetcode());
        assertTrue(book.getDailyDungeonInfoListCount() >= 2);
        var points = new java.util.LinkedHashMap<Integer, Integer>();
        for (var row : book.getDailyDungeonInfoListList()) {
            assertEquals(row.getRecommendDungeonId(), row.getRecommendDungeonEntryInfo().getDungeonId());
            assertTrue(row.getHaoiogcmaimList().contains(row.getRecommendDungeonId()));
            points.put(row.getDungeonEntryId(), row.getRecommendDungeonId());
            if (points.size() == 2) break;
        }
        assertEquals(2, points.size());
        var batch = DungeonEntryInfoReq.newBuilder().setJpmdjmadpil(true);
        points.keySet().forEach(id -> batch.addScenePointIdList(Uint32Pair.newBuilder().setKey(3).setValue(id)));
        client.send(23010, batch.build().toByteArray());
        var data = DungeonEntryInfoRsp.parseFrom(client.receive(25586));
        assertTrue(data.getJpmdjmadpil());
        assertEquals(2, data.getDungeonEntryPointListCount());
        for (var point : data.getDungeonEntryPointListList()) {
            assertEquals(3, point.getSceneId());
            assertEquals(points.get(point.getPointId()), point.getRecommendDungeonId());
        }
        int first = points.keySet().iterator().next();
        client.send(23010, DungeonEntryInfoReq.newBuilder().setSceneId(3).setPointId(first).build().toByteArray());
        var single = DungeonEntryInfoRsp.parseFrom(client.receive(25586));
        assertFalse(single.getJpmdjmadpil());
        assertEquals(first, single.getPointId());
        assertEquals(data.getDungeonEntryListList(), single.getDungeonEntryListList());
        assertEquals(used, player.getWeeklyBossChestNum());
    }

    private static void assertHomeStatus(LoopbackClient client, Player player) throws Exception {
        var home = player.getHome();
        assertEquals(player.getUid(), home.getOwnerUid());
        var level = emu.grasscutter.data.GameData.getHomeWorldLevelDataMap().get(home.getLevel());
        assertNotNull(level);
        assertEquals(0, HomeComfortInfoNotify.parseFrom(client.receive(24226)).getModuleInfoListCount());
        // A locked home must not send an empty 27499 before the next ordered snapshot.
        assertFalse(client.buffered.containsKey(27499), "Locked home sent HomeBasicInfoNotify");
        assertEquals(0, HomeMarkPointNotify.parseFrom(client.receive(5234)).getMarkPointDataListCount());
        var resources = HomeResourceNotify.parseFrom(client.receive(26107));
        assertEquals(level.getHomeCoinStoreLimit(), resources.getHomeCoin().getStoreLimit());
        assertEquals(level.getHomeFetterExpStoreLimit(), resources.getFetterExp().getStoreLimit());
        assertEquals(0, resources.getHomeCoin().getStoreValue());
        assertEquals(0, resources.getFetterExp().getStoreValue());
        assertEquals(0, PlayerHomeCompInfoNotify.parseFrom(client.receive(25564))
                .getCompInfo().getUnlockedModuleIdListCount());
        assertEquals(0, FurnitureCurModuleArrangeCountNotify.parseFrom(client.receive(27587))
                .getFurnitureArrangeCountListCount());
        for (int opcode : new int[] {6736, 21929, 748, 23838, 24948, 22804}) client.receive(opcode);

        // Consume the login notifications first, then require a fresh response to each request.
        client.buffered.remove(25564);
        client.buffered.remove(27587);
        client.send(9546, new byte[0]);
        var comp = PlayerHomeCompInfoNotify.parseFrom(client.receive(25564));
        assertTrue(comp.hasCompInfo());
        assertEquals(0, comp.getCompInfo().getUnlockedModuleIdListCount());
        client.send(498, new byte[0]);
        assertEquals(0, FurnitureCurModuleArrangeCountNotify.parseFrom(client.receive(27587))
                .getFurnitureArrangeCountListCount());
        client.send(28799, new byte[0]);
        var status = FurnitureMakeRsp.parseFrom(client.receive(5508));
        assertEquals(0, status.getRetcode());
        assertTrue(status.getFurnitureMakeSlotNum() > 0);
        assertEquals(level.getFurnitureMakeSlotCount(), status.getFurnitureMakeSlotNum());
        assertEquals(0, status.getFurnitureMakeSlot().getFurnitureMakeDataListCount());
        client.send(4386, new byte[0]);
        assertEquals(0, client.receive(25452).length);
        assertTrue(home.getSceneMap().isEmpty());
        assertTrue(home.getMainHouseMap().isEmpty());
    }

    private static void assertQuestItemGiving(LoopbackClient client, Player player) throws Exception {
        // Giving 1 in the pinned resources asks for five of item 100001, followed by two zero rows.
        var bag = player.getInventory();
        client.buffered.remove(27680);
        player.getQuestManager().addGiveItemAction(1);
        var start = GivingRecordNotify.parseFrom(client.receive(27680)).getGivingRecordListList().stream()
                .filter(row -> row.getGivingId() == 1).findFirst().orElseThrow();
        assertFalse(start.getIsFinished());
        assertEquals(Map.of(100001, 0), start.getMaterialCntMapMap());
        assertTrue(bag.addItem(100001, 5));
        long guid = bag.getItemById(100001).getGuid();
        var req = ItemGivingReq.newBuilder().setGivingId(1)
                .addItemParamList(ItemParam.newBuilder().setItemId(100001).setCount(5))
                .putItemGuidCountMap(guid, 5);
        client.send(3192, req.clone().putItemGuidCountMap(guid, 4).build().toByteArray());
        assertEquals(631, ItemGivingRsp.parseFrom(client.receive(4706)).getRetcode());
        assertEquals(5, bag.getItemCountById(100001));
        client.send(3192, req.build().toByteArray());
        var paid = ItemGivingRsp.parseFrom(client.receive(4706));
        assertEquals(0, paid.getRetcode());
        assertEquals(1, paid.getGivingId());
        assertEquals(List.of(guid), StoreItemDelNotify.parseFrom(client.receive(24980)).getGuidListList());
        var done = GivingRecordNotify.parseFrom(client.receive(27680)).getGivingRecordListList().stream()
                .filter(row -> row.getGivingId() == 1).findFirst().orElseThrow();
        assertTrue(done.getIsFinished());
        assertEquals(Map.of(100001, 5), done.getMaterialCntMapMap());
        client.send(3192, req.build().toByteArray());
        assertEquals(632, ItemGivingRsp.parseFrom(client.receive(4706)).getRetcode());
        assertNull(bag.getItemByGuid(guid));
    }

    private static void assertQuestBargain(LoopbackClient client, Player player) throws Exception {
        client.send(26676, new byte[0]);
        assertTrue(GetAllActivatedBargainDataRsp.parseFrom(client.receive(22497)).getSnapshotListList().isEmpty());
        var bag = player.getInventory();
        assertEquals(0, bag.getItemCountById(100496));
        assertTrue(bag.addItem(100496, 22000));
        player.getQuestManager().startBargain(1);
        var start = BargainStartNotify.parseFrom(client.receive(22198));
        assertEquals(1, start.getBargainId());
        int mood = start.getSnapshot().getCurMood();
        assertTrue(mood >= 85 && mood <= 95);
        client.send(27398, new byte[] {96, 1});
        assertEquals(mood, GetBargainDataRsp.parseFrom(client.receive(25632)).getSnapshot().getCurMood());
        var req = BargainOfferPriceReq.newBuilder().setBargainId(1);
        client.send(29926, req.setPrice(1).build().toByteArray());
        var low = BargainOfferPriceRsp.parseFrom(client.receive(3140));
        assertEquals(0, low.getRetcode());
        assertEquals(1, low.getBargainResultValue());
        assertEquals(mood - 30, low.getCurMood());
        assertEquals(22000, bag.getItemCountById(100496));
        client.buffered.remove(7608);
        client.send(29926, req.setPrice(20000).build().toByteArray());
        var success = BargainOfferPriceRsp.parseFrom(client.receive(3140));
        assertEquals(0, success.getRetcode());
        assertEquals(0, success.getBargainResultValue());
        var balance = StoreItemChangeNotify.parseFrom(client.receive(7608)).getItemList(0);
        assertEquals(100496, balance.getItemId());
        assertEquals(2000, balance.getMaterial().getCount());
        client.send(29926, req.build().toByteArray());
        assertEquals(405, BargainOfferPriceRsp.parseFrom(client.receive(3140)).getRetcode());
        assertEquals(2000, bag.getItemCountById(100496));
        player.getQuestManager().stopBargain(1);
        client.receive(5746);
    }

    private static void assertBeachRoute(LoopbackClient client, Player player, SceneEntityInfo spawned)
            throws Exception {
        // Acknowledge the second local plot (35100). Only avatar movement may satisfy 35107/35101.
        client.buffered.remove(24303);
        client.buffered.remove(27761);
        client.send(6284, new byte[] {8, 1, 0x58, 4, 0x68, (byte) 0x9c, (byte) 0x92, 2});
        assertEquals(0, AddQuestContentProgressRsp.parseFrom(client.receive(816)).getRetcode());
        awaitQuestUpdates(client, 3, 35100);
        awaitQuestUpdates(client, 2, 35107, 35101);
        // The resource group 133003901 defines a sphere around each of these beach landmarks.
        for (int id : new int[] {35107, 35101}) {
            var step = spawned.toBuilder();
            var position = step.getMotionInfoBuilder().getPosBuilder();
            if (id == 35107) position.setX(2694.94f).setY(194.50f).setZ(-1660.63f);
            else position.setX(2682.78f).setY(197.47f).setZ(-1639.49f);
            client.moveAndWait(step.build(), 4);
            var met = ServerCondMeetQuestListUpdateNotify.parseFrom(client.receive(27761));
            assertEquals(List.of(id), met.getAddQuestIdListList());
            awaitQuestUpdates(client, 3, id);
            assertEquals(3, player.getQuestManager().getQuestById(id).getState().getValue());
        }
        awaitQuestUpdates(client, 2, 35106);
    }

    private static void awaitQuestUpdates(LoopbackClient client, int state, int... ids) throws Exception {
        var pending = new java.util.HashSet<Integer>();
        for (int id : ids) pending.add(id);
        for (int i = 0; i < 128 && !pending.isEmpty(); i++) {
            for (var quest : QuestListUpdateNotify.parseFrom(client.receive(24303)).getQuestListList()) {
                if (quest.getState() == state) pending.remove(quest.getQuestId());
            }
        }
        assertTrue(pending.isEmpty(), "Missing quest updates " + pending + " in state " + state);
    }

    private static void assertBeachWaypoint(LoopbackClient client, Player player, SceneEntityInfo spawned)
            throws Exception {
        // Independent 7.2 fields. Travel uses 2/5, activation uses 2/8.
        byte[] activate = {0x10, 3, 0x40, 6};
        client.send(26942, new byte[] {0x10, 3, 0x28, 6});
        var denied = SceneTransToPointRsp.parseFrom(client.receive(2443));
        assertEquals(501, denied.getRetcode());
        assertEquals(3, denied.getSceneId());
        assertEquals(6, denied.getPointId());
        client.send(20494, activate);
        assertEquals(501, UnlockTransPointRsp.parseFrom(client.receive(6339)).getRetcode());
        assertFalse(player.getUnlockedScenePoints(3).contains(6));

        assertBeachRoute(client, player, spawned);
        var point = emu.grasscutter.data.GameData.getScenePointEntryById(3, 6).getPointData();
        var near = spawned.toBuilder();
        near.getMotionInfoBuilder().setPos(point.getPos().toProto());
        client.moveAndWait(near.build(), 4);
        assertTrue(player.getPosition().computeDistance(point.getPos()) < 2);
        assertBeachSighting(client, player);
        var currency = emu.grasscutter.game.props.PlayerProperty.PROP_PLAYER_HCOIN;
        int balance = player.getProperty(currency);
        int exp = player.getExp();
        client.buffered.remove(27727);
        client.send(20494, activate);
        var discovery = ScenePointUnlockNotify.parseFrom(client.receive(9454));
        assertEquals(3, discovery.getSceneId());
        assertEquals(List.of(6), discovery.getPointListList());
        assertEquals(0, UnlockTransPointRsp.parseFrom(client.receive(6339)).getRetcode());
        awaitQuestUpdates(client, 3, 35106);
        awaitQuestUpdates(client, 2, 35105);
        client.send(20494, activate);
        assertEquals(0, UnlockTransPointRsp.parseFrom(client.receive(6339)).getRetcode());
        assertEquals(balance + 5, player.getProperty(currency));
        var reason = PlayerPropChangeReasonNotify.parseFrom(client.receive(27727));
        assertEquals(PlayerProperty.PROP_PLAYER_EXP.getId(), reason.getPropType());
        assertEquals(10, reason.getReasonValue());
        assertEquals(exp, reason.getOldValue(), 0.01);
        assertEquals(exp + 10, reason.getCurValue(), 0.01);
        assertEquals(exp + 10, player.getExp());
        client.send(2720, new byte[0]);
        assertTrue(GetScenePointRsp.parseFrom(client.receive(28627)).getUnlockedPointListList().contains(6));
    }

    private static void assertBeachSighting(LoopbackClient client, Player player) throws Exception {
        // The five-byte beach report carries a monster definition ID, not an entity ID.
        byte[] report = {8, (byte) 0xf9, (byte) 0xaf, (byte) 0xc5, 9};
        var before = player.getCodex().animalSnapshot();
        assertTrue(player.getScene().hasVisibleMonster(player, 20011001));
        var slime = player.getScene().getEntities().values().stream()
                .filter(e -> e instanceof EntityMonster m && m.getMonsterData().getId() == 20011001)
                .findFirst().orElseThrow();
        // Replay the island AI report against a real combat entity. The following replies
        // mark ordered processing of the notification and must still recognize the slime.
        var bytes = new java.io.ByteArrayOutputStream();
        var writer = com.google.protobuf.CodedOutputStream.newInstance(bytes);
        writer.writeUInt32(6, slime.getId());
        writer.flush();
        client.send(9194, bytes.toByteArray());
        client.send(1882, report);
        var delta = UnknownFieldSet.parseFrom(client.receive(4537));
        assertEquals(Set.of(11), delta.asMap().keySet());
        assertArrayEquals(java.util.Arrays.copyOfRange(report, 1, report.length),
                delta.getField(11).getLengthDelimitedList().get(0).toByteArray());
        assertEquals(0, client.receive(6075).length);
        client.send(1882, report);
        assertEquals(0, client.receive(6075).length);
        assertTrue(client.buffered.getOrDefault(4537, new ArrayDeque<>()).isEmpty());
        assertSame(slime, player.getScene().getEntityById(slime.getId()));
        assertTrue(slime.isAlive());
        assertEquals(List.of(20011001), player.getCodex().seenMonsterSnapshot());
        assertEquals(before, player.getCodex().animalSnapshot());
    }

    private static void reach(LoopbackClient client, SceneEntityInfo spawned, float x, float y,
            float z, int... quests) throws Exception {
        var motion = spawned.getMotionInfo().toBuilder().setStateValue(4);
        motion.getPosBuilder().setX(x).setY(y).setZ(z);
        client.reportMotion(EntityMoveInfo.newBuilder().setEntityId(spawned.getEntityId()).setMotionInfo(motion));
        awaitQuestUpdates(client, 3, quests);
    }

    private static void reportPlot(LoopbackClient client, int id) throws Exception {
        var bytes = new java.io.ByteArrayOutputStream();
        var writer = com.google.protobuf.CodedOutputStream.newInstance(bytes);
        writer.writeUInt32(1, 1);
        writer.writeUInt32(11, 4);
        writer.writeUInt32(13, id);
        writer.flush();
        client.send(6284, bytes.toByteArray());
        assertEquals(0, AddQuestContentProgressRsp.parseFrom(client.receive(816)).getRetcode());
    }

    private static void talkToPaimon(LoopbackClient client, int talkId) throws Exception {
        var talk = emu.grasscutter.net.proto.NpcTalkReqOuterClass.NpcTalkReq.newBuilder()
                .setTalkId(talkId).build();
        client.send(28616, talk.toByteArray());
        var ack = emu.grasscutter.net.proto.NpcTalkRspOuterClass.NpcTalkRsp.parseFrom(client.receive(20221));
        assertEquals(talkId, ack.getCurTalkId());
        assertEquals(0, ack.getRetcode());
    }

    private static void assertFirstStatue(LoopbackClient client, Player player, SceneEntityInfo spawned)
            throws Exception {
        var avatar = player.getAvatars().getAvatarById(player.getMainCharacterId());
        assertEquals(701, avatar.getSkillDepotId());
        assertEquals(Map.of(100550, 1), spawned.getAvatar().getSkillLevelMapMap());
        client.buffered.remove(25666);
        // Follow the resource-defined triggers in group 133003901, then talk to Paimon.
        reach(client, spawned, 2617.578f, 215.982f, -1606.063f, 35103, 35105);
        awaitQuestUpdates(client, 2, 35102);
        reach(client, spawned, 2599.943f, 223.800f, -1588.645f, 35102);
        awaitQuestUpdates(client, 2, 35200);
        reach(client, spawned, 2621.815f, 229.771f, -1499.395f, 35200);
        awaitQuestUpdates(client, 2, 35201);
        reach(client, spawned, 2613.420f, 235.480f, -1485.881f, 35201);
        awaitQuestUpdates(client, 2, 35202);
        talkToPaimon(client, 35216);
        awaitQuestUpdates(client, 3, 35202);
        awaitQuestUpdates(client, 2, 35203);
        reportPlot(client, 35203);
        assertEquals(2, player.getQuestManager().getQuestById(35203).getState().getValue());
        // Plot 35203 also requires crossing the water-side trigger 1172.
        reach(client, spawned, 2586.743f, 211.480f, -1345.347f, 35203);
        awaitQuestUpdates(client, 2, 35204);
        reach(client, spawned, 2563.581f, 213.539f, -1330.246f, 35204);
        awaitQuestUpdates(client, 2, 35205);
        // Visiting point 7 and leaving its region must not grant the statue or the skills.
        client.send(25959, new byte[] {24, 7, 32, 3});
        client.send(3410, new byte[] {16, 7, 64, 3});
        client.send(2720, new byte[0]);
        assertFalse(GetScenePointRsp.parseFrom(client.receive(28627)).getUnlockedPointListList().contains(7));
        assertEquals(701, avatar.getSkillDepotId());
        assertFalse(player.getUnlockedScenePoints(3).contains(7));
        reportPlot(client, 35205);
        awaitQuestUpdates(client, 3, 35205);
        var payload = client.receive(25666);
        var fields = UnknownFieldSet.parseFrom(payload);
        assertEquals(List.of(704L), fields.getField(7).getVarintList());
        assertEquals(List.of((long) spawned.getEntityId()), fields.getField(10).getVarintList());
        assertEquals(List.of(avatar.getGuid()), fields.getField(14).getVarintList());
        assertEquals(3, fields.getField(2).getLengthDelimitedList().size());
        var change = emu.grasscutter.net.proto.AvatarSkillDepotChangeNotifyOuterClass
                .AvatarSkillDepotChangeNotify.parseFrom(payload);
        assertEquals(spawned.getEntityId(), change.getEntityId());
        assertEquals(avatar.getGuid(), change.getAvatarGuid());
        assertEquals(704, change.getSkillDepotId());
        assertEquals(Map.of(100553, 1, 10067, 1, 10068, 1), change.getSkillLevelMapMap());
        var team = SceneTeamUpdateNotify.parseFrom(client.receive(1144));
        assertEquals(1, team.getSceneTeamAvatarListCount());
        var member = team.getSceneTeamAvatarList(0);
        assertEquals(spawned.getEntityId(), member.getEntityId());
        assertEquals(avatar.getGuid(), member.getAvatarGuid());
        assertEquals(704, member.getAvatarInfo().getSkillDepotId());
        assertEquals(704, member.getSceneAvatarInfo().getSkillDepotId());
        assertEquals(704, member.getSceneEntityInfo().getAvatar().getSkillDepotId());
        assertEquals(change.getSkillLevelMapMap(), member.getAvatarInfo().getSkillLevelMapMap());
        assertEquals(change.getSkillLevelMapMap(), member.getSceneAvatarInfo().getSkillLevelMapMap());
        assertEquals(change.getSkillLevelMapMap(), member.getSceneEntityInfo().getAvatar().getSkillLevelMapMap());
        awaitQuestUpdates(client, 2, 35301);
        assertTrue(player.getUnlockedScenePoints(3).contains(7));
        assertEquals(emu.grasscutter.game.props.ElementType.Wind, player.getMainCharacterElement());
        // Both requests arrive together when the statue reveals the map.
        client.send(20856, new byte[0]);
        client.send(29401, new byte[0]);
        assertArrayEquals(new byte[0], client.receive(25684));
        assertArrayEquals(new byte[0], client.receive(27248));

        talkToPaimon(client, 35328);
        awaitQuestUpdates(client, 3, 35301);
        awaitQuestUpdates(client, 2, 35302);
        // 7.2 EvtDoSkillSuccNotify for the same traveler, using independent field numbers.
        var bytes = new java.io.ByteArrayOutputStream();
        var writer = com.google.protobuf.CodedOutputStream.newInstance(bytes);
        writer.writeUInt32(13, spawned.getEntityId());
        writer.writeUInt32(14, 10067);
        writer.flush();
        client.send(21893, bytes.toByteArray());
        awaitQuestUpdates(client, 3, 35302);
        awaitQuestUpdates(client, 2, 35309);
    }

    private static void assertPartyReplacement(LoopbackClient client, Player player) throws Exception {
        // Model a returning player's party without the traveler in any of its four slots.
        var ids = List.of(10000150, 10000020, 10000089, 10000031);
        var party = ids.stream().map(Avatar::new).toList();
        client.buffered.remove(3231);
        client.buffered.remove(5724);
        for (var avatar : party) {
            player.addAvatar(avatar, false);
            var added = AvatarAddNotify.parseFrom(client.receive(3231));
            assertEquals(avatar.getGuid(), added.getAvatar().getGuid());
            assertFalse(added.getIsInTeam());
            var equipped = AvatarEquipChangeNotify.parseFrom(client.receive(5724));
            assertEquals(avatar.getGuid(), equipped.getAvatarGuid());
            assertEquals(avatar.getWeapon().getGuid(), equipped.getEquipGuid());
            assertEquals(avatar.getWeapon().getItemId(), equipped.getItemId());
            assertTrue(equipped.hasWeapon());
        }
        var guids = party.stream().map(Avatar::getGuid).toList();
        var team = player.getTeamManager();
        long traveler = team.getCurrentCharacterGuid();
        assertEquals(1, team.getCurrentTeamId());
        var edit = SetUpAvatarTeamReq.newBuilder()
                .setTeamId((3 + 19529) ^ 63709)
                .addAllAvatarTeamGuidList(guids);
        client.send(28691, edit.build().toByteArray());
        var reserve = SetUpAvatarTeamRsp.parseFrom(client.receive(4254));
        assertEquals(3, (reserve.getTeamId() ^ 27354) + 65504);
        assertEquals(0, (reserve.getRetcode() ^ 9379) + 51228);
        assertEquals(guids, reserve.getAvatarTeamGuidListList());
        assertEquals(traveler, team.getCurrentCharacterGuid());
        var roster = AvatarTeamUpdateNotify.parseFrom(client.receive(29481));
        assertEquals(List.of(traveler), roster.getAvatarTeamMapOrThrow(1).getAvatarGuidListList());
        assertEquals(guids, roster.getAvatarTeamMapOrThrow(3).getAvatarGuidListList());
        client.send(28691, edit.clone().setAvatarTeamGuidList(1, guids.get(0)).build().toByteArray());
        var duplicate = SetUpAvatarTeamRsp.parseFrom(client.receive(4254));
        assertNotEquals(0, (duplicate.getRetcode() ^ 9379) + 51228);
        assertEquals(ids, team.getTeams().get(3).getAvatars());
        client.send(28798, new byte[] {0x60, 2});
        assertNotEquals(0, ChooseCurAvatarTeamRsp.parseFrom(client.receive(8831)).getRetcode());
        assertEquals(1, team.getCurrentTeamId());
        client.buffered.remove(25838);
        client.send(28798, new byte[] {0x60, 3});
        var selected = ChooseCurAvatarTeamRsp.parseFrom(client.receive(8831));
        assertEquals(0, selected.getRetcode());
        assertEquals(3, selected.getCurTeamId());
        assertEquals(3, team.getCurrentTeamId());
        assertEquals(2, team.getHexenzirkelCount());
        assertArrayEquals(new byte[] {0x4a, 2, 8, 2}, client.receive(25838));
        var entries = SceneTeamUpdateNotify.parseFrom(client.receive(1144)).getSceneTeamAvatarListList();
        assertEquals(4, entries.size());
        assertEquals(4, entries.stream().map(m -> m.getEntityId()).distinct().count());
        for (int i = 0; i < entries.size(); i++) {
            var member = entries.get(i);
            assertEquals(i == 0, member.getIsPlayerCurAvatar());
            assertEquals(i == 0, member.getIsOnScene());
            assertEquals(ids.get(i).intValue(), member.getAvatarInfo().getAvatarId());
            var model = member.getAvatarInfo().getExcelInfo();
            assertNotEquals(0L, model.getPrefabPathHash());
            assertEquals(model, member.getSceneAvatarInfo().getExcelInfo());
            assertEquals(model, member.getSceneEntityInfo().getAvatar().getExcelInfo());
            assertEquals(guids.get(i).longValue(), member.getAvatarGuid());
            assertEquals(1, member.getEntityId() >>> 27);
            assertEquals(6, member.getWeaponEntityId() >>> 27);
            assertEquals(member.getAvatarGuid(), member.getSceneAvatarInfo().getGuid());
            assertEquals(member.getEntityId(), member.getSceneEntityInfo().getIntMotionInfo().getEntityId());
            assertTrue(member.getAvatarInfo().getFightPropMapOrThrow(2000) > 0);
        }
        long next = guids.get(1);
        client.send(4204, ChangeAvatarReq.newBuilder().setGuid(next).build().toByteArray());
        assertEquals(next, ChangeAvatarRsp.parseFrom(client.receive(23219)).getCurGuid());
        assertEquals(next, client.spawnedAvatar(entries.get(1).getEntityId()).getAvatar().getGuid());
        assertEquals(next, team.getCurrentCharacterGuid());

        client.send(28691, edit.clone().setCurAvatarGuid((guids.get(3) + 41090L) ^ 1583L)
                .build().toByteArray());
        var preferred = SetUpAvatarTeamRsp.parseFrom(client.receive(4254));
        assertEquals(guids.get(3).longValue(), (preferred.getCurAvatarGuid() ^ 14049L) - 3667L);
        assertEquals(guids.get(3).longValue(), team.getCurrentCharacterGuid());
        // Editing the active slot also republishes the same party count before the reply.
        assertArrayEquals(new byte[] {0x4a, 2, 8, 2}, client.receive(25838));
        assertTrue(client.buffered.get(25838).isEmpty());

        // Removing the selected member must return the replacement's GUID, not the old one.
        client.send(28691, edit.clearAvatarTeamGuidList().addAvatarTeamGuidList(guids.get(2))
                .build().toByteArray());
        var reduced = SetUpAvatarTeamRsp.parseFrom(client.receive(4254));
        assertEquals(List.of(guids.get(2)), reduced.getAvatarTeamGuidListList());
        assertEquals(guids.get(2).longValue(), (reduced.getCurAvatarGuid() ^ 14049L) - 3667L);
        assertEquals(guids.get(2).longValue(), team.getCurrentCharacterGuid());
        assertEquals(0, team.getHexenzirkelCount());
        assertArrayEquals(new byte[] {0x4a, 0}, client.receive(25838));
        assertEquals(List.of(10000007), team.getTeams().get(1).getAvatars());
    }

    private record Packet(int opcode, byte[] payload) {}

    /** Local KCP test transport for the server's ordinary account login. */
    private static final class LoopbackClient implements KcpListener, AutoCloseable {
        private final KcpClient client = new KcpClient();
        private final ClientWireFields wireFields = new ClientWireFields();
        private final CompletableFuture<Ukcp> connected = new CompletableFuture<>();
        private final LinkedBlockingQueue<Packet> incoming = new LinkedBlockingQueue<>();
        private final Map<Integer, ArrayDeque<byte[]>> buffered = new HashMap<>();
        private final Ukcp connection;
        private int sequence;

        SceneEntityInfo spawnedAvatar(int entityId) throws Exception {
            // Scene content can arrive before the player's own spawn. Only accept an avatar
            // from the enter-done exchange, not an unrelated world entity of the same opcode.
            for (var bytes : buffered.getOrDefault(4469, new ArrayDeque<>())) {
                for (var entity : SceneEntityAppearNotify.parseFrom(bytes).getEntityListList()) {
                    if (entity.hasAvatar() && entity.getEntityId() == entityId) return entity;
                }
            }
            return fail("No matching avatar appeared before EnterSceneDoneRsp");
        }

        void moveAndWait(SceneEntityInfo avatar, int state) throws Exception {
            var motion = avatar.getMotionInfo().toBuilder().setStateValue(state);
            motion.getPosBuilder().setX(motion.getPos().getX() + 1);
            reportMotion(EntityMoveInfo.newBuilder().setEntityId(avatar.getEntityId()).setMotionInfo(motion));
        }

        void turnAndWait(SceneEntityInfo avatar, float yaw) throws Exception {
            var motion = avatar.getMotionInfo().toBuilder().setStateValue(2);
            motion.getRotBuilder().setY(yaw);
            reportMotion(EntityMoveInfo.newBuilder().setEntityId(avatar.getEntityId()).setMotionInfo(motion));
        }

        private void reportMotion(EntityMoveInfo.Builder move) throws Exception {
            var combat = CombatInvocationsNotify.newBuilder().addInvokeList(CombatInvokeEntry.newBuilder()
                    .setArgumentTypeValue(7).setForwardTypeValue(7).setCombatData(move.build().toByteString()));
            send(24007, UnionCmdNotify.newBuilder().addCmdList(UnionCmd.newBuilder()
                    .setMessageId(5791).setBody(combat.build().toByteString())).build().toByteArray());
            // The ordered unpause reply is a barrier for the preceding one-way motion packet.
            send(28734, new byte[0]);
            receive(24681);
        }

        LoopbackClient(int port) throws Exception {
            var config = new ChannelConfig();
            config.nodelay(true, 20, 2, true);
            config.setMtu(1400);
            config.setSndwnd(256);
            config.setRcvwnd(256);
            config.setTimeoutMillis(30_000);
            config.setUseConvChannel(true);
            client.init(config, this);
            client.connect(new InetSocketAddress(LOOPBACK, port), config);
            try {
                connection = connected.get(10, TimeUnit.SECONDS);
            } catch (Exception failure) {
                client.stop();
                throw failure;
            }
        }

        void send(int opcode, byte[] payload) {
            var frame = new BasePacket(opcode, ++sequence);
            frame.setData(payload);
            var wire = frame.build();
            Crypto.xor(wire, Crypto.DISPATCH_KEY);
            var buffer = Unpooled.wrappedBuffer(wire);
            try {
                assertTrue(connection.write(buffer));
            } finally {
                buffer.release();
            }
        }

        byte[] receive(int opcode) throws InterruptedException {
            var queued = buffered.get(opcode);
            if (queued != null && !queued.isEmpty()) return queued.removeFirst();

            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(12);
            while (System.nanoTime() < deadline) {
                var packet = incoming.poll(deadline - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (packet == null) break;
                wireFields.observe(packet.opcode(), packet.payload());
                if (packet.opcode() == opcode) return packet.payload();
                buffered.computeIfAbsent(packet.opcode(), key -> new ArrayDeque<>()).add(packet.payload());
            }
            return fail("Timed out waiting for CmdId " + opcode + ". Buffered CmdIds " + buffered.keySet());
        }

        @Override
        public void onConnected(Ukcp channel) {
            connected.complete(channel);
        }

        @Override
        public void handleReceive(ByteBuf buffer, Ukcp channel) {
            var wire = new byte[buffer.readableBytes()];
            buffer.getBytes(buffer.readerIndex(), wire);
            Crypto.xor(wire, Crypto.DISPATCH_KEY);
            var frame = ByteBuffer.wrap(wire);
            while (frame.hasRemaining()) {
                assertEquals(0x4567, Short.toUnsignedInt(frame.getShort()));
                int opcode = Short.toUnsignedInt(frame.getShort());
                int headerLength = Short.toUnsignedInt(frame.getShort());
                int length = frame.getInt();
                frame.position(frame.position() + headerLength);
                byte[] payload = new byte[length];
                frame.get(payload);
                assertEquals(0x89ab, Short.toUnsignedInt(frame.getShort()));
                incoming.add(new Packet(opcode, payload));
            }
        }

        @Override
        public void handleException(Throwable failure, Ukcp channel) {
            connected.completeExceptionally(failure);
        }

        @Override
        public void handleClose(Ukcp channel) {}

        @Override
        public void close() {
            client.stop();
            for (var packet : incoming) wireFields.observe(packet.opcode(), packet.payload());
            wireFields.verify();
        }
    }
}
