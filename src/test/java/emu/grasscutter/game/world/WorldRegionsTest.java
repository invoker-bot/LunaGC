package emu.grasscutter.game.world;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.data.excels.scene.LimitRegionData;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.net.proto.SceneDataNotifyOuterClass.SceneDataNotify;
import emu.grasscutter.server.packet.send.PacketSceneDataNotify;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorldRegionsTest {
    @Test
    void groupsOnlyGatedWorldBoundariesAndSortsTiesById() {
        var rows = new Gson().fromJson("""
                [
                  {"sceneId":3,"id":19,"order":2,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"A"},
                  {"sceneId":3,"id":21,"order":1,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"B"},
                  {"sceneId":3,"id":18,"order":2,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"C"},
                  {"sceneId":4,"id":12,"order":1,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"A"},
                  {"sceneId":4,"id":10,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"H","hidePaimon":true},
                  {"sceneId":4,"id":11,"type":"LIMIT_REGION_TYPE_BIGWORLD"},
                  {"sceneId":5,"id":20,"type":"LIMIT_REGION_TYPE_ACTIVITY","openstate":"D"},
                  {"sceneId":3,"id":22,"type":"LIMIT_REGION_TYPE_BIGWORLD","openstate":"  "}
                ]
                """, LimitRegionData[].class);
        var index = WorldRegions.indexBoundaries(List.of(rows));
        assertEquals(Set.of(3, 4), index.keySet());
        assertEquals(List.of(21, 18, 19), index.get(3).getLimitedRegionListList());
        assertEquals(List.of(12), index.get(4).getLimitedRegionListList());
    }

    @Test
    void sceneSnapshotDoesNotLeakTagsFromAnotherSceneOrChangeLegacyBytes() throws Exception {
        Grasscutter.getConfig();
        var player = new Player();
        player.getSceneTags().put(3, Set.of(101));
        player.getSceneTags().put(4, Set.of(301));
        var bytes = new PacketSceneDataNotify(player).getData();
        if (BuildConfig.VERSION.equals("7.2.0")) {
            var scene = SceneDataNotify.parseFrom(bytes);
            assertEquals(3, scene.getSceneId());
            assertEquals(List.of(101), scene.getSceneTagIdListList());
            assertTrue(WorldRegions.forScene(Integer.MAX_VALUE).getLimitedRegionListList().isEmpty());
        } else {
            assertArrayEquals(new byte[] {0x18, 3}, bytes);
        }
    }
}
