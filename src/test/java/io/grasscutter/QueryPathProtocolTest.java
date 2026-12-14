package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.MathQuaternionOuterClass.MathQuaternion;
import emu.grasscutter.net.proto.ObstacleInfoOuterClass.ObstacleInfo;
import emu.grasscutter.net.proto.ObstacleModifyNotifyOuterClass.ObstacleModifyNotify;
import emu.grasscutter.net.proto.PacketHeadOuterClass.PacketHead;
import emu.grasscutter.net.proto.QueryPathReqOuterClass.QueryPathReq;
import emu.grasscutter.net.proto.QueryPathRspOuterClass.QueryPathRsp;
import emu.grasscutter.net.proto.VectorOuterClass.Vector;
import emu.grasscutter.net.proto.Vector3IntOuterClass.Vector3Int;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerObstacleModifyNotify;
import emu.grasscutter.server.packet.recv.HandlerQueryPathReq;
import java.util.*;
import org.junit.jupiter.api.*;

class QueryPathProtocolTest {
    private final List<BasePacket> sent = new ArrayList<>();
    private final byte[] header = PacketHead.newBuilder().setClientSequenceId(19).build().toByteArray();
    private GameSession session;

    @BeforeEach
    void attach() {
        var player = new Player();
        player.setSceneId(3);
        session = new GameSession(null) {
            @Override public Player getPlayer() { return player; }
            @Override public void send(BasePacket packet) { sent.add(packet); }
        };
    }

    static byte[] beachQuery() {
        // Reconstructed from the field log. It prints only the first four destination vectors.
        return HexFormat.of().parseHex("080310dd04"
                + "1a0f0dec0b2345157a9264431df007c0c4"
                + "420f0d79ee2245157a9264431d0259c0c4"
                + "420f0dec0b2345157a9264431dbba3bfc4"
                + "420f0d45dc2245157a9264431df9e8bfc4"
                + "420f0d933b2345157a9264431df9e8bfc4"
                + "4802");
    }

    @Test
    void beachRequestGetsAnOrderedDirectSegmentAndKeepsItsQueryId() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(2302, HandlerQueryPathReq.class.getAnnotation(Opcodes.class).value());
        var req = QueryPathReq.parseFrom(beachQuery());
        assertEquals(3, req.getSceneId());
        assertEquals(605, req.getQueryId());
        assertEquals(2, req.getQueryTypeValue());
        assertEquals(4, req.getDestinationPosCount());
        assertEquals(2608.7451, req.getSourcePos().getX(), 0.001);
        assertEquals(-1538.7815, req.getDestinationPos(0).getZ(), 0.001);
        new HandlerQueryPathReq().handle(session, header, beachQuery());
        assertEquals(1, sent.size());
        assertEquals(2377, sent.get(0).getOpcode());
        var wire = UnknownFieldSet.parseFrom(sent.get(0).getData());
        assertEquals(Set.of(4, 8, 13), wire.asMap().keySet());
        assertEquals(List.of(605L), wire.getField(8).getVarintList());
        assertEquals(List.of(1L), wire.getField(13).getVarintList());
        assertEquals(List.of(req.getSourcePos().toByteString(), req.getDestinationPos(0).toByteString()),
                wire.getField(4).getLengthDelimitedList());
    }

    private QueryPathReq.Builder valid() {
        return QueryPathReq.newBuilder().setQueryId(31).setSceneId(3).setQueryTypeValue(1)
                .setSourcePos(Vector.newBuilder().setX(1).setZ(-10))
                .addDestinationPos(Vector.newBuilder().setX(2).setZ(-11));
    }

    private QueryPathRsp query(QueryPathReq.Builder req) throws Exception {
        sent.clear();
        new HandlerQueryPathReq().handle(session, header, req.build().toByteArray());
        assertEquals(1, sent.size());
        assertEquals(PacketOpcodes.QueryPathRsp, sent.get(0).getOpcode());
        assertEquals(19, PacketHead.parseFrom(sent.get(0).getHeader()).getClientSequenceId());
        var response = QueryPathRsp.parseFrom(sent.get(0).getData());
        assertEquals(31, response.getQueryId());
        assertEquals(3, session.getPlayer().getSceneId());
        return response;
    }

    @Test
    void missingDestinationStillCompletesTheRequest() throws Exception {
        var reply = query(valid().clearDestinationPos());
        assertEquals(6002, reply.getRetcode());
        assertEquals(0, reply.getQueryStatusValue());
        assertTrue(reply.getCornersList().isEmpty());
        if (BuildConfig.VERSION.equals("7.2.0")) {
            var fields = UnknownFieldSet.parseFrom(sent.get(0).getData());
            assertEquals(List.of(6002L), fields.getField(15).getVarintList());
        }
    }

    @Test
    void missingSourceWrongSceneAndInvalidCoordinatesDoNotProducePaths() throws Exception {
        assertEquals(6003, query(valid().setSceneId(8)).getRetcode());
        assertEquals(6001, query(valid().clearSourcePos()).getRetcode());
        assertEquals(6001, query(valid().setSourcePos(Vector.newBuilder().setY(Float.NaN))).getRetcode());
        var invalid = valid().setDestinationPos(0, Vector.newBuilder().setZ(Float.POSITIVE_INFINITY));
        assertEquals(6002, query(invalid).getRetcode());
        assertEquals(0, query(invalid).getCornersCount());
        assertNotEquals(0, query(valid().setQueryTypeValue(24)).getRetcode());
    }

    @Test
    void normalQueryPreservesCoordinatesIncludingZero() throws Exception {
        var req = valid().setSourcePos(Vector.getDefaultInstance());
        var response = query(req);
        assertEquals(0, response.getRetcode());
        assertEquals(1, response.getQueryStatusValue());
        assertEquals(List.of(req.getSourcePos(), req.getDestinationPos(0)), response.getCornersList());
    }

    private void modify(byte[] payload) throws Exception {
        sent.clear();
        new HandlerObstacleModifyNotify().handle(session, header, payload);
        assertTrue(sent.isEmpty(), "obstacle deltas are one-way");
    }

    private void apply(int scene, ObstacleInfo obstacle) throws Exception {
        modify(ObstacleModifyNotify.newBuilder().setSceneId(scene).addAddObstacles(obstacle)
                .build().toByteArray());
    }

    private static Vector point(float x, float y, float z) {
        return Vector.newBuilder().setX(x).setY(y).setZ(z).build();
    }

    private static ObstacleInfo.Builder box() {
        return ObstacleInfo.newBuilder().setObstacleId(-7).setShapeValue(1).setCenter(point(2, 0, 0))
                .setExtents(Vector3Int.newBuilder().setX(150).setY(50).setZ(25));
    }

    static byte[] beachBox() {
        // One box reconstructed from the initial scene 3 packet's logged fields.
        return HexFormat.of().parseHex("5803723e"
                + "0a140d7b14ae3e150ad763bf1d0ad7233e25cdcc4c3e"
                + "200148a8f18c8ef8ffffffff01"
                + "520f0d04701c45157bd099431dd521ccc4"
                + "6a0808fa01103218fa01");
    }

    @Test
    void beachBoxRetainsNegativeInstanceIdAndCanBeRemoved() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        assertEquals(2330, HandlerObstacleModifyNotify.class.getAnnotation(Opcodes.class).value());
        var bytes = beachBox();
        var row = ObstacleModifyNotify.parseFrom(bytes).getAddObstacles(0);
        assertEquals(-2117912408, row.getObstacleId());
        assertEquals(250, row.getExtents().getX());
        assertEquals(1, row.getShapeValue());
        assertEquals(-0.89, row.getRotation().getY(), 0.001);
        var p = row.getCenter();
        var request = valid().setSourcePos(point(p.getX() - 10, p.getY(), p.getZ()))
                .setDestinationPos(0, point(p.getX() + 10, p.getY(), p.getZ()));
        modify(bytes);
        modify(bytes);
        assertEquals(6002, query(request).getRetcode());
        assertEquals(0, query(request).getCornersCount());
        modify(HexFormat.of().parseHex("58037a0aa8f18c8ef8ffffffff01"));
        assertEquals(0, query(request).getRetcode());
    }

    @Test
    void rotationCentimetresAndFirstReachableCandidateAreRespected() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var request = valid().setSourcePos(point(0, 0, 1)).setDestinationPos(0, point(4, 0, 1));
        apply(3, box().build());
        assertEquals(0, query(request).getRetcode());
        apply(3, box().setRotation(MathQuaternion.newBuilder().setY(.71f).setW(.71f)).build());
        assertEquals(6002, query(request).getRetcode());
        var alternative = point(0, 0, 3);
        request.addDestinationPos(alternative);
        assertEquals(6002, query(request).getRetcode());
        for (int type : List.of(2, 3)) {
            var response = query(request.setQueryTypeValue(type));
            assertEquals(0, response.getRetcode());
            assertEquals(alternative, response.getCorners(1));
        }
    }

    @Test
    void invalidDeltasAndOtherScenesCannotReplaceTheCurrentSessionState() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        var request = valid().setSourcePos(point(0, 0, 0)).setDestinationPos(0, point(4, 0, 0));
        apply(4, box().build());
        assertEquals(0, query(request).getRetcode());
        apply(3, box().build());
        modify(new byte[] {0x58, 3, 0x72, 6});
        apply(3, box().setCenter(point(Float.NaN, 0, 0)).build());
        apply(3, box().setShapeValue(13).setCenter(point(100, 0, 0)).build());
        apply(3, box().setRotation(MathQuaternion.getDefaultInstance()).build());
        assertEquals(6002, query(request).getRetcode());
        var previous = session;
        attach();
        assertEquals(0, query(request).getRetcode());
        session = previous;
        session.getPlayer().setEnterSceneToken(72);
        assertEquals(0, query(request).getRetcode());
    }

    @Test
    void capsuleEndCapsDoNotBlockTheWholeBoundingBox() throws Exception {
        assumeTrue(BuildConfig.VERSION.equals("7.2.0"));
        apply(3, box().setShapeValue(0)
                .setExtents(Vector3Int.newBuilder().setX(50).setY(100).setZ(50)).build());
        var request = valid().setSourcePos(point(0, .9f, .4f))
                .setDestinationPos(0, point(4, .9f, .4f));
        assertEquals(0, query(request).getRetcode());
        request.setSourcePos(point(0, .9f, .1f)).setDestinationPos(0, point(4, .9f, .1f));
        assertEquals(6002, query(request).getRetcode());
    }
}
