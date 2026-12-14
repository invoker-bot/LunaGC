package emu.grasscutter.game.activity.musicgame;

import emu.grasscutter.game.activity.*;
import emu.grasscutter.game.props.ActivityType;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.utils.JsonUtils;

@GameActivity(ActivityType.NEW_ACTIVITY_MUSIC_GAME)
public class MusicGameActivityHandler extends ActivityHandler {

    @Override
    public void onInitPlayerActivityData(PlayerActivityData playerActivityData) {
        var musicGamePlayerData = MusicGamePlayerData.create();

        playerActivityData.setDetail(musicGamePlayerData);
    }

    @Override
    public void onProtoBuild(
            PlayerActivityData playerActivityData,
            ActivityInfoOuterClass.ActivityInfo.Builder activityInfo) {
        var detail = MusicGameActivityDetailInfoOuterClass.MusicGameActivityDetailInfo.newBuilder();
        var data = getMusicGamePlayerData(playerActivityData);
        if (data != null && data.getMusicGameRecord() != null) {
            data.getMusicGameRecord().forEach((id, record) -> {
                if (id != null && id > 0 && record != null && id == record.getMusicId()
                        && record.getMaxCombo() >= 0 && record.getMaxScore() >= 0)
                    detail.putMusicGameRecordMap(id, record.toProto());
            });
        }
        activityInfo.setMusicGameInfo(detail);
    }

    /** Reading a legacy activity must not replace its stored JSON. */
    public MusicGamePlayerData getMusicGamePlayerData(PlayerActivityData playerActivityData) {
        var json = playerActivityData == null ? null : playerActivityData.getDetail();
        return json == null || json.isBlank()
                ? MusicGamePlayerData.create()
                : JsonUtils.decode(json, MusicGamePlayerData.class);
    }

    public enum RecordResult { INVALID, ACCEPTED, NEW_HIGH_SCORE }

    public boolean setMusicGameRecord(
            PlayerActivityData playerActivityData, MusicGamePlayerData.MusicGameRecord newRecord) {
        return updateRecord(playerActivityData, newRecord) == RecordResult.NEW_HIGH_SCORE;
    }

    public RecordResult updateRecord(
            PlayerActivityData playerActivityData, MusicGamePlayerData.MusicGameRecord newRecord) {
        if (playerActivityData == null || newRecord == null || newRecord.getMusicId() <= 0
                || newRecord.getMaxScore() < 0 || newRecord.getMaxCombo() < 0) return RecordResult.INVALID;
        synchronized (playerActivityData) {
            var data = getMusicGamePlayerData(playerActivityData);
            if (data == null || data.getMusicGameRecord() == null) return RecordResult.INVALID;
            var saved = data.getMusicGameRecord().get(newRecord.getMusicId());
            if (saved == null || saved.getMusicId() != newRecord.getMusicId()) return RecordResult.INVALID;

            boolean higher = newRecord.getMaxScore() > saved.getMaxScore();
            if (!higher && newRecord.getMaxCombo() <= saved.getMaxCombo()) return RecordResult.ACCEPTED;
            saved.setMaxScore(Math.max(newRecord.getMaxScore(), saved.getMaxScore()));
            saved.setMaxCombo(Math.max(newRecord.getMaxCombo(), saved.getMaxCombo()));
            playerActivityData.setDetail(data);
            playerActivityData.save();
            return higher ? RecordResult.NEW_HIGH_SCORE : RecordResult.ACCEPTED;
        }
    }

    public void setMusicGameCustomBeatmapRecord(
            PlayerActivityData playerActivityData, MusicGamePlayerData.CustomBeatmapRecord newRecord) {
        var musicGamePlayerData = getMusicGamePlayerData(playerActivityData);
        musicGamePlayerData.getOthersCustomBeatmapRecord().put(newRecord.getMusicShareId(), newRecord);

        playerActivityData.setDetail(musicGamePlayerData);
        playerActivityData.save();
    }

    public void addPersonalBeatmap(
            PlayerActivityData playerActivityData, MusicGameBeatmap musicGameBeatmap) {
        var musicGamePlayerData = getMusicGamePlayerData(playerActivityData);
        musicGamePlayerData
                .getPersonalCustomBeatmapRecord()
                .put(
                        musicGameBeatmap.getMusicShareId(),
                        MusicGamePlayerData.CustomBeatmapRecord.of()
                                .musicShareId(musicGameBeatmap.getMusicShareId())
                                .build());

        playerActivityData.setDetail(musicGamePlayerData);
        playerActivityData.save();
    }

    public void removePersonalBeatmap(
            PlayerActivityData playerActivityData, MusicGameBeatmap musicGameBeatmap) {
        var musicGamePlayerData = getMusicGamePlayerData(playerActivityData);
        musicGamePlayerData.getPersonalCustomBeatmapRecord().remove(musicGameBeatmap.getMusicShareId());

        playerActivityData.setDetail(musicGamePlayerData);
        playerActivityData.save();
    }
}
