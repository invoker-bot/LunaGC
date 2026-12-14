package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.game.activity.PlayerActivityData;
import emu.grasscutter.game.activity.musicgame.MusicGameActivityHandler;
import emu.grasscutter.game.activity.musicgame.MusicGamePlayerData;
import emu.grasscutter.game.activity.musicgame.MusicGamePlayerData.MusicGameRecord;
import emu.grasscutter.net.proto.ActivityInfoOuterClass.ActivityInfo;
import java.util.*;
import org.junit.jupiter.api.Test;

class MusicActivityRecordTest {
    private final MusicGameActivityHandler handler = new MusicGameActivityHandler();

    private static MusicGameRecord record(int score, int combo) {
        return MusicGameRecord.of().musicId(21).maxScore(score).maxCombo(combo).build();
    }

    private static class Data extends PlayerActivityData {
        int writes;
        Data() {
            setDetail(MusicGamePlayerData.of()
                    .musicGameRecord(new HashMap<>(Map.of(21, record(800, 35))))
                    .personalCustomBeatmapRecord(new HashMap<>())
                    .othersCustomBeatmapRecord(new HashMap<>()).build());
        }

        @Override public void save() { writes++; }
    }

    @Test
    void newHighScoreIsMeasuredAgainstThePreviousBest() {
        var data = new Data();
        assertTrue(handler.setMusicGameRecord(data, record(900, 10)));
        assertFalse(handler.setMusicGameRecord(data, record(900, 20)));
        assertFalse(handler.setMusicGameRecord(data, record(750, 40)));
        assertEquals(2, data.writes);
        assertEquals(record(900, 40), handler.getMusicGamePlayerData(data).getMusicGameRecord().get(21));
    }

    @Test
    void scoreAndComboAreBothVisibleInTheActivitySnapshot() {
        var data = new Data();
        var info = ActivityInfo.newBuilder();
        handler.onProtoBuild(data, info);
        var song = info.getMusicGameInfo().getMusicGameRecordMapOrThrow(21);
        assertEquals(800, song.getMaxScore());
        assertEquals(35, song.getMaxCombo());
        assertEquals(0, data.writes);
    }

    @Test
    void aMissingOrMalformedSongDoesNotCreateARecordOrOverwriteOtherSongs() {
        var data = new Data();
        var before = data.getDetail();
        var unknown = record(100, 100);
        unknown.setMusicId(19);
        assertEquals(MusicGameActivityHandler.RecordResult.INVALID, handler.updateRecord(data, unknown));
        unknown.setMusicId(0);
        assertFalse(handler.setMusicGameRecord(data, unknown));
        assertFalse(handler.setMusicGameRecord(data, record(-1, 150)));
        assertFalse(handler.setMusicGameRecord(data, record(999, -1)));
        assertEquals(before, data.getDetail());
        assertEquals(0, data.writes);
    }

    @Test
    void aLegacySnapshotLeavesMissingAndUnreadableDetailUntouched() {
        var data = new Data();
        for (var detail : Arrays.asList(null, "", "{bad", "{}", "null")) {
            data.setDetailJson(detail);
            var info = ActivityInfo.newBuilder();
            handler.onProtoBuild(data, info);
            assertTrue(info.hasMusicGameInfo());
            if (detail != null && !detail.isEmpty()) {
                assertEquals(MusicGameActivityHandler.RecordResult.INVALID,
                        handler.updateRecord(data, record(1250, 150)));
            }
            assertEquals(detail, data.getDetail());
            assertEquals(0, data.writes);
        }
    }

    @Test
    void malformedRowsCannotMaskAValidSongOrPublishAnotherSongsScore() {
        var data = new Data();
        var value = handler.getMusicGamePlayerData(data);
        value.getMusicGameRecord().put(31, record(999, 100));
        value.getMusicGameRecord().put(32, null);
        data.setDetail(value);
        var info = ActivityInfo.newBuilder();
        handler.onProtoBuild(data, info);
        var songs = info.getMusicGameInfo().getMusicGameRecordMapMap();
        assertEquals(Set.of(21), songs.keySet());
        assertEquals(800, songs.get(21).getMaxScore());
        assertEquals(0, data.writes);
    }
}
