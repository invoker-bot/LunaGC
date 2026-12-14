package emu.grasscutter.game.friends;

import static com.mongodb.client.model.Filters.in;
import static com.mongodb.client.model.Projections.include;
import static emu.grasscutter.config.Configuration.GAME_INFO;

import emu.grasscutter.GameConstants;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.ProfileCosmetics;
import emu.grasscutter.net.proto.BeyondPlayerSocialInfoOuterClass.BeyondPlayerSocialInfo;
import emu.grasscutter.net.proto.ProfilePictureOuterClass.ProfilePicture;
import emu.grasscutter.server.game.GameServer;
import java.util.*;
import org.bson.Document;

/** Public sender cards for chat. An offline lookup must not hydrate or save a character. */
public final class PublicPlayerProfiles {
    private PublicPlayerProfiles() {}

    public static Map<Integer, BeyondPlayerSocialInfo> lookup(GameServer server, Set<Integer> uids) {
        var found = new HashMap<Integer, BeyondPlayerSocialInfo>();
        var offline = new ArrayList<Integer>();
        for (int uid : uids) {
            if (uid <= 0) continue;
            if (uid == GameConstants.SERVER_CONSOLE_UID) {
                var console = GAME_INFO.serverAccount;
                found.put(uid, card(uid, console.nickName, console.signature, console.nameCardId,
                        ProfilePicture.newBuilder().setAvatarId(console.avatarId).build()));
                continue;
            }
            var player = server.getPlayerByUid(uid);
            if (player == null) {
                offline.add(uid);
            } else {
                found.put(uid, card(uid, player.getNickname(), player.getSignature(),
                        player.getNameCardId(), player.getProfilePicture()));
            }
        }
        if (offline.isEmpty()) return found;

        // One projection for all missing UIDs, even when the request mixes online and offline users.
        var rows = DatabaseManager.getGameDatastore().getMapper().getCollection(Player.class)
                .withDocumentClass(Document.class)
                .find(in("_id", offline))
                .projection(include("nickname", "signature", "nameCardId", "headImage",
                        "profileCosmetics.pictureId", "profileCosmetics.frameId"));
        for (var row : rows) {
            int uid = row.getInteger("_id");
            var cosmetics = row.get("profileCosmetics", Document.class);
            var portrait = ProfileCosmetics.toProto(
                    row.getInteger("headImage", 0),
                    cosmetics == null ? 0 : cosmetics.getInteger("pictureId", 0),
                    cosmetics == null ? 0 : cosmetics.getInteger("frameId", 0));
            found.put(uid, card(uid, row.getString("nickname"), row.getString("signature"),
                    row.getInteger("nameCardId", 210001), portrait));
        }
        return found;
    }

    private static BeyondPlayerSocialInfo card(
            int uid, String nickname, String signature, int nameCard, ProfilePicture picture) {
        return BeyondPlayerSocialInfo.newBuilder()
                .setUid(uid)
                .setNickname(Objects.requireNonNullElse(nickname, ""))
                .setSignature(Objects.requireNonNullElse(signature, ""))
                .setNameCardId(nameCard)
                .setProfilePicture(picture)
                .build();
    }
}
