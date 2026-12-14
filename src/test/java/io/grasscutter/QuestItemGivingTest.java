package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.ItemData;
import emu.grasscutter.data.excels.giving.*;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.inventory.*;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.ItemGiveRecord;
import emu.grasscutter.game.quest.QuestItemGiving;
import emu.grasscutter.game.quest.enums.QuestState;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GivingRecordNotifyOuterClass.GivingRecordNotify;
import emu.grasscutter.net.proto.ItemGivingReqOuterClass.ItemGivingReq;
import emu.grasscutter.net.proto.ItemGivingRspOuterClass.ItemGivingRsp;
import emu.grasscutter.net.proto.ItemParamOuterClass.ItemParam;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerItemGivingReq;
import emu.grasscutter.utils.JsonUtils;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;

class QuestItemGivingTest extends QuestTestFixture {
    private final List<Runnable> undo = new ArrayList<>();
    private final List<BasePacket> sent = new CopyOnWriteArrayList<>();
    private Player owner;
    private GameItem first;
    private GameItem other;

    private <T> void put(Map<Integer, T> table, int id, T row) {
        var old = table.put(id, row);
        undo.add(() -> {
            if (old == null) table.remove(id);
            else table.put(id, old);
        });
    }

    private GameItem stack(int id, int count) {
        var data = JsonUtils.decode("{id:" + id
                + ",itemType:'ITEM_MATERIAL',materialType:'MATERIAL_FOOD',stackLimit:999}", ItemData.class);
        data.onLoad();
        put(GameData.getItemDataMap(), id, data);
        var item = new GameItem(id, count);
        item.setOwner(owner);
        owner.getInventory().getItems().put(item.getGuid(), item);
        owner.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(item);
        DatabaseHelper.saveGameSync(item);
        return item;
    }

    private void config(int id, String method, String content, boolean remove) {
        var row = JsonUtils.decode("{id:" + id + ",givingType:'GIVING_TYPE_QUEST',givingMethod:'GIVING_METHOD_"
                + method + "',isRemoveItem:" + remove + "," + content + "}", GivingData.class);
        put(GameData.getGivingDataMap(), id, row);
    }

    @BeforeEach
    void prepare() throws Exception {
        store.getMapper().map(new Class<?>[] {Player.class, GameItem.class});
        owner = new Player();
        owner.setUid(10002);
        var session = new GameSession(player.server) {
            @Override public void send(BasePacket packet) { sent.add(packet); }
        };
        session.setPlayer(owner);
        owner.setWorld(new World(player.server, owner));
        owner.setScene(player.getScene());
        owner.getPlayerProgress().setPlayer(owner);
        first = stack(100001, 6);
        other = stack(100011, 8);
        config(1, "EXACT", "exactItems:[{id:100001,count:5},{id:0,count:0},{}]", true);
        config(2, "GROUP", "givingGroupCount:5,givingGroupIds:[1]", true);
        config(3, "VAGUE_GROUP", "givingGroupCount:3,givingGroupIds:[1,2]", true);
        config(4, "EXACT", "exactItems:[{id:100001,count:6}]", false);
        config(5, "FAST", "exactItems:[{id:100011,count:1},{},{}]", true);
        for (int id = 1; id <= 2; id++) {
            String items = id == 1 ? "[100001,100011]" : "[100012]";
            put(GameData.getGivingGroupDataMap(), id,
                    JsonUtils.decode("{id:" + id + ",itemIds:" + items + "}", GivingGroupData.class));
        }
    }

    @AfterEach
    void restore() throws InterruptedException {
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        Collections.reverse(undo);
        undo.forEach(Runnable::run);
    }

    private void activate(int id) {
        owner.getQuestManager().addGiveItemAction(id);
        sent.clear();
    }

    private ItemGiveRecord record(int id) {
        return owner.getPlayerProgress().getItemGivings().get(id);
    }

    private ItemGivingReq.Builder offer(int id, int item, int count) {
        return ItemGivingReq.newBuilder().setGivingId(id)
                .addItemParamList(ItemParam.newBuilder().setItemId(item).setCount(count));
    }

    private ItemGivingRsp request(ItemGivingReq.Builder req) throws Exception {
        sent.clear();
        new HandlerItemGivingReq().handle(owner.getSession(), new byte[0], req.build().toByteArray());
        var replies = sent.stream().filter(p -> p.getOpcode() == PacketOpcodes.ItemGivingRsp).toList();
        assertEquals(1, replies.size(), "Every submission needs a reply");
        return ItemGivingRsp.parseFrom(replies.get(0).getData());
    }

    @Test
    void configuredExactItemsExcludeResourcePaddingAndFastNeedsNoGroup() {
        activate(1);
        assertEquals(Map.of(100001, 0), record(1).getGivenItems());
        activate(5);
        assertEquals(Map.of(100011, 0), record(5).getGivenItems());
    }

    @Test
    void oneSubmissionWithBothRepresentationsCostsOnceAndSurvivesReload() throws Exception {
        activate(1);
        var req = offer(1, 100001, 5).putItemGuidCountMap(first.getGuid(), 5);
        var result = request(req);
        assertEquals(0, result.getRetcode());
        assertEquals(1, result.getGivingId());
        assertEquals(1, first.getCount());
        assertTrue(record(1).isFinished());
        assertEquals(Map.of(100001, 5), record(1).getGivenItems());
        var notify = sent.stream().filter(p -> p.getOpcode() == PacketOpcodes.GivingRecordNotify)
                .findFirst().orElseThrow();
        assertTrue(GivingRecordNotify.parseFrom(notify.getData()).getGivingRecordList(0).getIsFinished());
        assertEquals(632, request(req).getRetcode());
        assertEquals(1, first.getCount());
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        var saved = store.find(Player.class).first();
        assertNotNull(saved);
        assertTrue(saved.getPlayerProgress().getItemGivings().get(1).isFinished());
        assertEquals(1, store.find(GameItem.class).filter(
                dev.morphia.query.experimental.filters.Filters.eq("itemId", 100001)).first().getCount());
    }

    @Test
    void inactiveWrongConflictingAndOverflowedOffersDoNotConsume() throws Exception {
        assertEquals(633, request(offer(1, 100001, 5)).getRetcode());
        activate(1);
        for (var req : List.of(offer(1, 100011, 5), offer(1, 100001, 4), offer(1, 100001, 6),
                offer(1, 100001, 0), offer(1, 100001, -1), ItemGivingReq.newBuilder().setGivingId(1),
                offer(1, 100001, 5).putItemGuidCountMap(other.getGuid(), 5),
                offer(1, 100001, 5).putItemGuidCountMap(first.getGuid(), 4),
                offer(1, 100001, 5).putItemGuidCountMap(99999L, 5),
                offer(1, 100001, Integer.MAX_VALUE).addItemParamList(
                        ItemParam.newBuilder().setItemId(100001).setCount(6)))) {
            assertEquals(631, request(req).getRetcode());
            assertFalse(record(1).isFinished());
            assertEquals(6, first.getCount());
            assertEquals(8, other.getCount());
        }
    }

    @Test
    void oneAllowedGroupCanMixStacksAndFullConsumptionRemovesTheSameGuid() throws Exception {
        activate(2);
        assertEquals(0, record(2).getGroupId());
        var req = offer(2, 100001, 2).addItemParamList(ItemParam.newBuilder().setItemId(100011).setCount(3));
        assertEquals(1, request(req).getGivingGroupId());
        assertEquals(4, first.getCount());
        assertEquals(5, other.getCount());
        activate(3);
        var result = request(ItemGivingReq.newBuilder().setGivingId(3).putItemGuidCountMap(first.getGuid(), 3));
        assertEquals(0, result.getRetcode());
        assertEquals(1, result.getGivingGroupId());
        assertEquals(1, first.getCount());
        config(6, "EXACT", "exactItems:[{id:100001,count:1}]", true);
        activate(6);
        assertEquals(0, request(offer(6, 100001, 1)).getRetcode());
        assertNull(owner.getInventory().getItemByGuid(first.getGuid()));
        assertNull(owner.getInventory().getItemById(100001));
    }

    @Test
    void nonConsumingRequestsStillRequireOwnership() throws Exception {
        activate(4);
        first.setCount(5);
        assertEquals(631, request(offer(4, 100001, 6)).getRetcode());
        first.setCount(6);
        assertEquals(0, request(offer(4, 100001, 6)).getRetcode());
        assertEquals(6, first.getCount());
    }

    @Test
    void failedInitialSaveNeverDebitsAndOneRetryCanPay() throws Exception {
        activate(1);
        var service = new QuestItemGiving(owner, obj -> {
            if (obj instanceof Player) throw new IllegalStateException("Controlled player outage");
            DatabaseHelper.saveGameSync(obj);
        });
        assertNotEquals(0, service.submit(offer(1, 100001, 5).build()).code().getNumber());
        assertEquals(6, first.getCount());
        assertFalse(record(1).isFinished());
        assertNull(record(1).getPayment());
        assertEquals(631, request(offer(1, 100011, 5)).getRetcode());
        assertEquals(6, first.getCount());
        assertEquals(0, request(offer(1, 100001, 5)).getRetcode());
        assertEquals(1, first.getCount());
    }

    @Test
    void recoverySkipsTheAlreadyDeletedStackAndFinishesOnlyTheRemainingPayment() throws Exception {
        config(7, "EXACT", "exactItems:[{id:100001,count:6},{id:100011,count:2}]", true);
        activate(7);
        assertTrue(DatabaseHelper.awaitIdle(Duration.ofSeconds(5)));
        var service = new QuestItemGiving(owner, value -> {
            if (value == other) throw new IllegalStateException("Controlled second stack failure");
            DatabaseHelper.saveGameSync(value);
        });
        var offer = offer(7, 100001, 6)
                .addItemParamList(ItemParam.newBuilder().setItemId(100011).setCount(2)).build();
        assertNotEquals(0, service.submit(offer).code().getNumber());
        assertFalse(record(7).isFinished());
        assertNotNull(record(7).getPayment());
        assertNull(owner.getInventory().getItemById(100001));
        assertEquals(8, other.getCount());
        assertThrows(IllegalStateException.class, () -> owner.getQuestManager().removeGivingItemAction(7));

        var restored = store.find(Player.class).first();
        assertNotNull(restored);
        owner.getSession().setPlayer(restored);
        restored.setWorld(new World(player.server, restored));
        restored.setScene(player.getScene());
        restored.getPlayerProgress().setPlayer(restored);
        var stack = store.find(GameItem.class)
                .filter(dev.morphia.query.experimental.filters.Filters.eq("itemId", 100011)).first();
        assertNotNull(stack);
        stack.setItemData(GameData.getItemDataMap().get(stack.getItemId()));
        stack.setOwner(restored);
        restored.getInventory().getItems().put(stack.getGuid(), stack);
        restored.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(stack);
        owner = restored;
        var recovery = new QuestItemGiving(owner);
        recovery.recover();
        recovery.recover();
        assertTrue(record(7).isFinished());
        assertNull(record(7).getPayment());
        assertEquals(6, stack.getCount());
        assertNull(owner.getInventory().getItemById(100001));
        assertEquals(632, recovery.submit(offer).code().getNumber());
    }

    @Test
    void lostWriteAcknowledgementDoesNotChargeTwice() throws Exception {
        activate(1);
        var service = new QuestItemGiving(owner, value -> {
            DatabaseHelper.saveGameSync(value);
            if (value == first) throw new IllegalStateException("Lost item acknowledgement");
        });
        var req = offer(1, 100001, 5).build();
        assertEquals(0, service.submit(req).code().getNumber());
        assertEquals(632, service.submit(req).code().getNumber());
        assertEquals(1, first.getCount());
    }

    @Test
    void twoRequestsRaceButOnlyOneCanFinish() throws Exception {
        activate(5);
        var req = offer(5, 100011, 1).build();
        var barrier = new CyclicBarrier(2);
        Callable<Integer> submit = () -> {
            barrier.await(3, TimeUnit.SECONDS);
            return new QuestItemGiving(owner).submit(req).code().getNumber();
        };
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(submit);
            var b = pool.submit(submit);
            var codes = List.of(a.get(5, TimeUnit.SECONDS), b.get(5, TimeUnit.SECONDS));
            assertEquals(List.of(0, 632), codes.stream().sorted().toList());
            assertEquals(7, other.getCount());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void acceptedDeliveryAdvancesTheMatchingObjectiveOnlyOnce() throws Exception {
        var quest = controlled("[{type:'QUEST_CONTENT_FINISH_ITEM_GIVING',param:[4,0]}]", "[]", "LOGIC_AND");
        owner = player;
        var stack = new GameItem(100001, 6);
        stack.setOwner(player);
        player.getInventory().getItems().put(stack.getGuid(), stack);
        player.getInventory().getInventoryTab(ItemType.ITEM_MATERIAL).onAddItem(stack);
        player.getQuestManager().addGiveItemAction(4);
        var service = new QuestItemGiving(player, ignored -> {});
        assertEquals(631, service.submit(offer(4, 100001, 5).build()).code().getNumber());
        drain();
        assertEquals(QuestState.QUEST_STATE_UNFINISHED, quest.getState());
        assertEquals(0, service.submit(offer(4, 100001, 6).build()).code().getNumber());
        drain();
        assertEquals(QuestState.QUEST_STATE_FINISHED, quest.getState());
        assertEquals(632, service.submit(offer(4, 100001, 6).build()).code().getNumber());
    }

    @Test
    void native72BindingMatchesTheIndependentWireLayout() {
        Assumptions.assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(3192, PacketOpcodes.ItemGivingReq);
        assertEquals(4706, PacketOpcodes.ItemGivingRsp);
        assertEquals(27680, PacketOpcodes.GivingRecordNotify);
        assertEquals(10, ItemGivingReq.ITEM_PARAM_LIST_FIELD_NUMBER);
        assertEquals(7, ItemGivingReq.ITEM_GUID_COUNT_MAP_FIELD_NUMBER);
        assertEquals(2, ItemGivingReq.GIVING_ID_FIELD_NUMBER);
        assertEquals(10, ItemGivingRsp.RETCODE_FIELD_NUMBER);
        assertEquals(14, ItemGivingRsp.GIVING_ID_FIELD_NUMBER);
        assertEquals(7, ItemGivingRsp.GIVING_GROUP_ID_FIELD_NUMBER);
    }
}
