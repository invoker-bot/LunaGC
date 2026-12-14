package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.props.PlayerProperty;
import emu.grasscutter.game.world.World;
import emu.grasscutter.net.proto.ClientLockGameTimeNotifyOuterClass.ClientLockGameTimeNotify;
import emu.grasscutter.net.proto.ClientSetGameTimeReqOuterClass.ClientSetGameTimeReq;
import emu.grasscutter.net.proto.ClientSetGameTimeRspOuterClass.ClientSetGameTimeRsp;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.server.packet.recv.*;
import org.junit.jupiter.api.*;

class WorldTimeLockTest extends QuestTestFixture {
    private World world;

    @BeforeEach
    void setupClock() {
        world = player.getWorld();
        world.getPlayers().add(player);
        player.getSession().setPlayer(player);
        player.updatePlayerGameTime(720000L);
        player.packets.clear();
    }

    private void clientLock(boolean value) throws Exception {
        var request = ClientLockGameTimeNotify.newBuilder().setIsLock(value).build();
        new HandlerClientLockGameTimeNotify().handle(player.getSession(), new byte[0], request.toByteArray());
    }

    @Test
    void soloClientLockIsTemporaryAndRejectsAnAbsoluteTimeChange() throws Exception {
        clientLock(true);
        assertTrue(world.isTimeLocked());
        assertEquals(0, player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED));
        long time = world.getWorldTime();
        var req = ClientSetGameTimeReq.newBuilder().setGameTime(1500).setIsForceSet(true).build();
        new HandlerClientSetGameTimeReq().handle(player.getSession(), new byte[0], req.toByteArray());
        var response = ClientSetGameTimeRsp.parseFrom(player.packets.get(player.packets.size() - 1).getData());
        assertEquals(Retcode.RET_PLAYER_TIME_LOCKED_VALUE, response.getRetcode());
        assertEquals(time, world.getWorldTime());
        clientLock(false);
        assertFalse(world.isTimeLocked());
    }

    @Test
    void clientAndStoryLocksCannotClearEachOther() throws Exception {
        world.lockTime(true);
        clientLock(false);
        assertTrue(world.isTimeLocked());
        assertEquals(1, player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED));
        clientLock(true);
        world.lockTime(false);
        assertTrue(world.isTimeLocked());
        assertEquals(0, player.getProperty(PlayerProperty.PROP_IS_GAME_TIME_LOCKED));
        clientLock(false);
        assertFalse(world.isTimeLocked());
    }

    @Test
    void unlockingDoesNotAddTimeSpentInACutscene() throws Exception {
        world.lockTime(true);
        long frozen = world.getWorldTime();
        replaceField(World.class, world, "lastUpdateTime", System.currentTimeMillis() - 900000L);
        world.lockTime(false);
        long after = world.getWorldTime();
        assertTrue(after >= frozen && after < frozen + 10000,
                "the 15-minute lock must not advance the game by 15 in-game hours");
    }

    @Test
    void departedAndCoopSessionsCannotFreezeTheHostClock() throws Exception {
        world.getPlayers().clear();
        clientLock(true);
        assertFalse(world.isTimeLocked());
        world.getPlayers().add(player);
        replaceField(World.class, world, "isMultiplayer", true);
        clientLock(true);
        assertFalse(world.isTimeLocked());
    }
}
