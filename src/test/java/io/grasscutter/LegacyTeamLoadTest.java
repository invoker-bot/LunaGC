package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import emu.grasscutter.GameConstants;
import emu.grasscutter.database.DatabaseHelper;
import emu.grasscutter.game.player.Player;
import org.junit.jupiter.api.Test;

class LegacyTeamLoadTest extends QuestTestFixture {
    @Test
    void missingTeamIsRepairedBeforeThePostLoadCallbackUsesIt() {
        store.getMapper().map(Player.class);
        var legacy = new Player();
        legacy.setUid(10019);
        assertNull(legacy.getTeamManager());
        DatabaseHelper.saveGameSync(legacy);
        var loaded = store.find(Player.class).first();
        assertNotNull(loaded);
        var teams = loaded.getTeamManager();
        assertSame(loaded, teams.getPlayer());
        assertEquals(1, teams.getCurrentTeamId());
        assertEquals(GameConstants.DEFAULT_TEAMS, teams.getTeams().size());
        teams.getTeams().get(1).getAvatars().add(10000007);
        DatabaseHelper.saveGameSync(loaded);
        assertEquals(java.util.List.of(10000007),
                store.find(Player.class).first().getTeamManager().getTeams().get(1).getAvatars());
    }
}
