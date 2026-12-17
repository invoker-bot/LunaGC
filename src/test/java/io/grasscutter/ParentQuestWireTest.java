package io.grasscutter;

import static org.junit.jupiter.api.Assertions.*;

import com.google.protobuf.UnknownFieldSet;
import emu.grasscutter.data.GameData;
import emu.grasscutter.game.quest.GameMainQuest;
import emu.grasscutter.game.quest.QuestEncryptionKey;
import org.junit.jupiter.api.Test;

class ParentQuestWireTest extends QuestTestFixture {
    @Test
    void noLegacyVideoFieldIsWrittenToANewerChapterSnapshot() throws Exception {
        var keys = GameData.getMainQuestEncryptionMap();
        var fixture = new QuestEncryptionKey();
        fixture.setMainQuestId(309);
        fixture.setEncryptionKey(9876L);
        var previous = keys.put(309, fixture);
        try {
            var chapter = new GameMainQuest(player, 309);
            for (boolean includeChildren : new boolean[] {true, false}) {
                var message = chapter.toProto(includeChildren);
                assertEquals(309, message.getParentQuestId());
                assertEquals(ClientWire.V72 ? 0L : 9876L, message.getVideoKey());
                if (ClientWire.V72) {
                    var fields = UnknownFieldSet.parseFrom(message.toByteArray());
                    assertTrue(fields.asMap().keySet().stream().noneMatch(key -> key >= 50000));
                }
            }
        } finally {
            if (previous == null) keys.remove(309);
            else keys.put(309, previous);
        }
    }
}
