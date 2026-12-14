package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.*;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.*;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.BargainOfferPriceReqOuterClass.BargainOfferPriceReq;
import emu.grasscutter.net.proto.BargainOfferPriceRspOuterClass.BargainOfferPriceRsp;
import emu.grasscutter.net.proto.GetAllActivatedBargainDataRspOuterClass.GetAllActivatedBargainDataRsp;
import emu.grasscutter.net.proto.GetBargainDataRspOuterClass.GetBargainDataRsp;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.*;
import emu.grasscutter.utils.JsonUtils;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.*;

class QuestBargainTest extends QuestTestFixture {
    private Player buyer;
    private GameItem payment;
    private ItemData previousItem;
    private BargainData previousBargain;
    private final List<BasePacket> replies = new ArrayList<>();

    private void configure(boolean remove) {
        var data = JsonUtils.decode("{id:1,expectedValue:[15,20],randomMood:[85,95],"
                + "single_fail_mood_deduction:30,moodLowLimit:1,mood_alert_limit:30,"
                + "deleteItem:" + remove + ",itemId:100496}", BargainData.class);
        GameData.getBargainDataMap().put(1, data);
    }

    @BeforeEach
    void attach() throws Exception {
        previousItem = GameData.getItemDataMap().get(100496);
        previousBargain = GameData.getBargainDataMap().get(1);
        configure(true);
        var item = JsonUtils.decode("{id:100496,itemType:'ITEM_MATERIAL',"
                + "materialType:'MATERIAL_QUEST',stackLimit:99999}", ItemData.class);
        item.onLoad();
        GameData.getItemDataMap().put(100496, item);
        store.getMapper().map(new Class<?>[] {Player.class, GameItem.class});
        buyer = new Player();
        buyer.setUid(10009);
        var session = new GameSession(player.server) {
            @Override public void send(BasePacket p) { replies.add(p); }
        };
        session.setPlayer(buyer);
        buyer.setWorld(new World(player.server, buyer));
        buyer.getPlayerProgress().setPlayer(buyer);
        buyer.setScene(player.getScene());
        payment = new GameItem(100496, 50);
        payment.setOwner(buyer);
        buyer.getInventory().getItems().put(payment.getGuid(), payment);
        buyer.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(payment);
        DatabaseHelper.saveGameSync(payment);
    }

    @AfterEach
    void restore() throws Exception {
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        if (previousBargain == null) GameData.getBargainDataMap().remove(1);
        else GameData.getBargainDataMap().put(1, previousBargain);
        if (previousItem == null) GameData.getItemDataMap().remove(100496);
        else GameData.getItemDataMap().put(100496, previousItem);
    }

    private void activate() {
        buyer.getPlayerProgress().getBargains().put(1, BargainRecord.builder()
                .bargainId(1).expectedPrice(18).lowestPrice(15).currentMood(85).build());
    }

    private BargainOfferPriceRsp offer(int price) throws Exception {
        replies.clear();
        var request = BargainOfferPriceReq.newBuilder().setBargainId(1).setPrice(price).build();
        new HandlerBargainOfferPriceReq().handle(buyer.getSession(), new byte[0], request.toByteArray());
        var packets = replies.stream().filter(p -> p.getOpcode() == PacketOpcodes.BargainOfferPriceRsp).toList();
        assertEquals(1, packets.size());
        return BargainOfferPriceRsp.parseFrom(packets.get(0).getData());
    }

    private GetAllActivatedBargainDataRsp snapshot() throws Exception {
        replies.clear();
        new HandlerGetAllActivatedBargainDataReq().handle(buyer.getSession(), new byte[0], new byte[0]);
        assertEquals(1, replies.size());
        assertEquals(PacketOpcodes.GetAllActivatedBargainDataRsp, replies.get(0).getOpcode());
        return GetAllActivatedBargainDataRsp.parseFrom(replies.get(0).getData());
    }

    @Test
    void listAndPriceQueriesUseNative72TagsWithoutSendingCompatibilityFields() throws Exception {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(26676, PacketOpcodes.GetAllActivatedBargainDataReq);
        assertEquals(22497, PacketOpcodes.GetAllActivatedBargainDataRsp);
        assertEquals(27398, PacketOpcodes.GetBargainDataReq);
        assertEquals(25632, PacketOpcodes.GetBargainDataRsp);
        assertEquals(29926, PacketOpcodes.BargainOfferPriceReq);
        assertEquals(3140, PacketOpcodes.BargainOfferPriceRsp);
        assertEquals(15, BargainOfferPriceReq.BARGAIN_ID_FIELD_NUMBER);
        assertEquals(11, BargainOfferPriceReq.PRICE_FIELD_NUMBER);
        assertEquals(3, BargainOfferPriceRsp.BARGAIN_RESULT_FIELD_NUMBER);
        assertEquals(14, BargainOfferPriceRsp.CUR_MOOD_FIELD_NUMBER);
        assertTrue(snapshot().getSnapshotListList().isEmpty());
        activate();
        var wire = UnknownFieldSet.parseFrom(snapshot().toByteArray());
        var row = UnknownFieldSet.parseFrom(wire.getField(3).getLengthDelimitedList().get(0));
        assertEquals(Set.of(8, 11), row.asMap().keySet());
        assertEquals(List.of(85L), row.getField(11).getVarintList());
        replies.clear();
        new HandlerGetBargainDataReq().handle(buyer.getSession(), new byte[0], new byte[] {96, 1});
        assertEquals(1, replies.size());
        assertEquals(1, GetBargainDataRsp.parseFrom(replies.get(0).getData()).getSnapshot().getBargainId());
    }

    @Test
    void unopenedFinishedInvalidAndUnaffordableRequestsHaveDistinctReplies() throws Exception {
        assertEquals(404, offer(18).getRetcode());
        activate();
        assertNotEquals(0, offer(-1).getRetcode());
        assertNotEquals(0, offer(0).getRetcode());
        assertEquals(609, offer(51).getRetcode());
        assertEquals(50, payment.getCount());
        assertEquals(85, snapshot().getSnapshotList(0).getCurMood());
        var success = offer(18);
        assertEquals(0, success.getRetcode());
        assertEquals(0, success.getBargainResultValue());
        assertEquals(32, payment.getCount());
        assertEquals(405, offer(18).getRetcode());
        assertEquals(32, payment.getCount());
        assertTrue(snapshot().getSnapshotListList().isEmpty());
        assertTrue(store.find(Player.class).first().getPlayerProgress().getBargains().get(1).isFinished());
    }

    @Test
    void lowOffersFollowConfiguredMoodAndReachTerminalFailureWithoutPayment() throws Exception {
        activate();
        for (int mood : new int[] {55, 25, 1}) {
            var reply = offer(10);
            assertEquals(0, reply.getRetcode());
            assertEquals(mood, reply.getCurMood());
            assertEquals(mood == 1 ? 2 : 1, reply.getBargainResultValue());
        }
        assertEquals(405, offer(18).getRetcode());
        assertEquals(50, payment.getCount());
    }

    @Test
    void interruptedSettlementRecoversOneDebitAndNeverAcceptsASecondPrice() throws Exception {
        activate();
        var writes = new java.util.concurrent.atomic.AtomicInteger();
        var service = new QuestBargain(buyer, value -> {
            if (value == buyer && writes.incrementAndGet() == 2)
                throw new IllegalStateException("Controlled settlement failure");
            DatabaseHelper.saveGameSync(value);
        });
        assertEquals(1, service.offer(1, 20).code().getNumber());
        assertEquals(30, payment.getCount());
        assertTrue(buyer.getPlayerProgress().hasPendingQuestPayment());
        assertThrows(IllegalStateException.class, () -> buyer.getQuestManager().stopBargain(1));
        var resume = new QuestBargain(buyer);
        resume.recover();
        resume.recover();
        assertEquals(30, payment.getCount());
        assertFalse(buyer.getPlayerProgress().hasPendingQuestPayment());
        assertEquals(405, offer(19).getRetcode());
    }

    @Test
    void insufficientFundsAreTerminalOnlyWhenTheMinimumIsUnaffordable() throws Exception {
        activate();
        payment.setCount(14);
        assertEquals(609, offer(10).getRetcode());
        assertEquals(14, payment.getCount());
        assertTrue(snapshot().getSnapshotListList().isEmpty());
        assertEquals(405, offer(10).getRetcode());
    }

    @Test
    void nonDeletingBargainsKeepThePaymentItem() throws Exception {
        configure(false);
        activate();
        assertEquals(0, offer(19).getRetcode());
        assertEquals(50, payment.getCount());
    }
}
