package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.data.GameData;
import emu.grasscutter.data.excels.avatar.AvatarSkillDepotData;
import emu.grasscutter.data.excels.world.WorldAreaData;
import emu.grasscutter.game.entity.EntityAvatar;
import emu.grasscutter.game.props.ElementType;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AvatarChangeElementTypeRspOuterClass.AvatarChangeElementTypeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.recv.HandlerAvatarChangeElementTypeReq;
import emu.grasscutter.utils.JsonUtils;
import java.util.*;
import org.junit.jupiter.api.*;

class AvatarChangeElementRequestTest {
    private AbilityTestFixture env;
    private WorldAreaData original;
    private final List<BasePacket> replies = new ArrayList<>();
    private final List<ElementType> changes = new ArrayList<>();
    private GameSession session;

    @BeforeEach
    void setUp() throws Exception {
        env = new AbilityTestFixture();
        env.player.setSceneId(3);
        session = new GameSession(env.scene.getWorld().getServer()) {
            @Override public void send(BasePacket packet) { replies.add(packet); }
        };
        session.setPlayer(env.player);
        original = GameData.getWorldAreaDataMap().put(1100, JsonUtils.decode(
                "{id:1100,sceneID:3,areaID1:1,elementType:'Wind'}", WorldAreaData.class));
    }

    @AfterEach
    void close() {
        if (original == null) GameData.getWorldAreaDataMap().remove(1100);
        else GameData.getWorldAreaDataMap().put(1100, original);
        env.close();
    }

    private void addTraveler() {
        var depot = JsonUtils.decode(
                "{id:501,skills:[],talents:[],inherentProudSkillOpens:[]}", AvatarSkillDepotData.class);
        depot.onLoad();
        var previous = GameData.getAvatarSkillDepotDataMap().put(501, depot);
        try {
            var avatar = new SkillTalentLevelTest.RecordingAvatar(env.player, 10000005, depot) {
                @Override public boolean changeElement(ElementType element) {
                    changes.add(element);
                    return true;
                }
            };
            var entity = new EntityAvatar(env.scene, avatar) {
                @Override public void initAbilities() {}
            };
            env.player.getTeamManager().getActiveTeam().add(entity);
        } finally {
            if (previous == null) GameData.getAvatarSkillDepotDataMap().remove(501);
            else GameData.getAvatarSkillDepotDataMap().put(501, previous);
        }
    }

    private void request(byte[] wire, int expected) throws Exception {
        new HandlerAvatarChangeElementTypeReq().handle(session, new byte[0], wire);
        assertEquals(1, replies.size());
        var reply = replies.remove(0);
        if (ClientWire.V72) assertEquals(27121, reply.getOpcode());
        byte[] payload = reply.getData() == null ? new byte[0] : reply.getData();
        assertEquals(expected, AvatarChangeElementTypeRsp.parseFrom(payload).getRetcode());
        if (expected != 0) assertEquals(Set.of(ClientWire.forVersion(15, 8)),
                UnknownFieldSet.parseFrom(payload).asMap().keySet());
    }

    @Test
    void currentSceneAndAreaReachTheActiveAvatarOnce() throws Exception {
        assertEquals(ClientWire.forVersion(26128, 9279),
                HandlerAvatarChangeElementTypeReq.class.getAnnotation(Opcodes.class).value());
        addTraveler();
        request(ClientWire.fixture("100368cc08", "38cc085003"), 0);
        assertEquals(List.of(ElementType.Wind), changes);
    }

    @Test
    void anEmptyTeamIsNotPopulatedByTheRequest() throws Exception {
        request(ClientWire.fixture("100368cc08", "38cc085003"), Retcode.RET_SVR_ERROR_VALUE);
        assertTrue(changes.isEmpty());
        assertTrue(env.player.getTeamManager().getActiveTeam().isEmpty());
    }

    @Test
    void aStaleTeamIndexCannotChangeTheFirstAvatar() throws Exception {
        addTraveler();
        env.player.getTeamManager().setCurrentCharacterIndex(1);
        request(ClientWire.fixture("100368cc08", "38cc085003"), Retcode.RET_SVR_ERROR_VALUE);
        assertTrue(changes.isEmpty());
        assertEquals(1, env.player.getTeamManager().getCurrentCharacterIndex());
    }

    @Test
    void aStaleAreaOrAnUnknownRegionCannotChangeTheTraveler() throws Exception {
        addTraveler();
        request(ClientWire.fixture("100468cc08", "38cc085004"), Retcode.RET_SVR_ERROR_VALUE);
        request(new byte[0], Retcode.RET_SVR_ERROR_VALUE);
        assertTrue(changes.isEmpty());
    }
}
