package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.activity.*;
import emu.grasscutter.game.activity.condition.ActivityConditionExecutor;
import emu.grasscutter.net.proto.ActivityScheduleInfoNotifyOuterClass.ActivityScheduleInfoNotify;
import emu.grasscutter.server.packet.send.PacketActivityScheduleInfoNotify;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class ActivityTimestampTest {
    private static final ActivityConditionExecutor EMPTY = new ActivityConditionExecutor() {
        @Override public List<Integer> getMeetActivitiesConditions(List<Integer> ids) { return List.of(); }
        @Override public boolean meetsCondition(int id) { return false; }
    };

    private static void checkWindow(long begin, long end, int expectedBegin, int expectedEnd)
            throws Exception {
        var config = new ActivityConfigItem();
        config.setActivityId(5072);
        config.setActivityType(2202);
        config.setScheduleId(5072001);
        config.setBeginTime(new Date(begin));
        config.setEndTime(new Date(end));
        config.onLoad();
        config.validateTimes();
        var handler = new DefaultActivityHandler();
        handler.setActivityConfigItem(config);
        var detail = handler.toProto(null, EMPTY, begin);
        var wire = new PacketActivityScheduleInfoNotify(List.of(config), begin);
        var schedule = ActivityScheduleInfoNotify.parseFrom(wire.getData()).getActivityScheduleList(0);
        assertAll(
                () -> assertEquals(expectedBegin, schedule.getBeginTime()),
                () -> assertEquals(expectedBegin, detail.getBeginTime()),
                () -> assertEquals(expectedBegin, detail.getFirstDayStartTime()),
                () -> assertEquals(expectedEnd, schedule.getEndTime()),
                () -> assertEquals(expectedEnd, detail.getEndTime()),
                () -> assertTrue(schedule.getIsOpen()),
                () -> assertEquals(begin, config.getBeginTime().getTime()),
                () -> assertEquals(end, config.getEndTime().getTime()),
                () -> assertTrue(config.isActiveAt(end - 1)),
                () -> assertFalse(config.isActiveAt(end)));
    }

    @Test
    void bundledMusicActivityUsesTheScheduleCeilingWithoutRewritingItsEndDate() throws Exception {
        long begin = Instant.parse("2022-04-30T16:00:00Z").toEpochMilli();
        long end = Instant.parse("2999-05-01T15:59:59Z").toEpochMilli();
        checkWindow(begin, end, Math.toIntExact(begin / 1000), Integer.MAX_VALUE);
    }

    @Test
    void validTimestampsRetainWholeSecondsThroughTheEditorLimit() throws Exception {
        checkWindow(1_800_000_000_999L, 1_801_000_000_501L, 1_800_000_000, 1_801_000_000);
        checkWindow(0, Integer.MAX_VALUE * 1000L, 0, Integer.MAX_VALUE);
    }

    @Test
    void futureSchedulesCannotWrapToTheEpoch() throws Exception {
        checkWindow((1L << 32) * 1000, Long.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }
}
