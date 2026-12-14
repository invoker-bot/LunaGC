package emu.grasscutter.game.friends;

import static com.mongodb.client.model.Filters.*;
import static com.mongodb.client.model.Projections.include;
import static emu.grasscutter.config.Configuration.GAME_INFO;

import emu.grasscutter.GameConstants;
import emu.grasscutter.database.DatabaseManager;
import emu.grasscutter.game.achievement.Achievements;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.ProfileCosmetics;
import emu.grasscutter.net.proto.BeyondPlayerSocialInfoOuterClass.BeyondPlayerSocialInfo;
import emu.grasscutter.net.proto.ProfilePictureOuterClass.ProfilePicture;
import emu.grasscutter.net.proto.SocialShowAvatarInfoOuterClass.SocialShowAvatarInfo;
import emu.grasscutter.server.game.GameServer;
import java.util.*;
import org.bson.Document;

/** Queries for public cards must not run character initialization or create missing records. */
public final class PublicPlayerProfiles {
    private PublicPlayerProfiles() {}

    public static int finishedAchievementCount(int uid) {
        var row = DatabaseManager.getGameDatastore().getMapper().getCollection(Achievements.class)
                .withDocumentClass(Document.class)
                .find(eq("uid", uid))
                .projection(include("finishedAchievementNum"))
                .first();
        return row == null ? 0 : number(row, "finishedAchievementNum", 0);
    }

    public static List<SocialShowAvatarInfo> showcase(Player player) {
        var configured = player.getShowAvatarList();
        if (configured == null || configured.isEmpty()) return List.of();
        var ids = new LinkedHashSet<Integer>();
        for (var id : configured) if (id != null && id > 0) ids.add(id);
        if (ids.isEmpty()) return List.of();

        var found = new HashMap<Integer, SocialShowAvatarInfo>();
        if (player.isOnline()) {
            for (int id : ids) {
                var avatar = player.getAvatars().getAvatarById(id);
                if (avatar == null || avatar.getTrialAvatarId() != 0) continue;
                found.put(id, appearance(id, avatar.getLevel(), avatar.getCostume()));
            }
        } else {
            // AvatarStorage.loadFromDatabase initializes the traveler's depot and saves it.
            // Reading a stranger's display needs just these three fields.
            var rows = DatabaseManager.getGameDatastore().getMapper().getCollection(Avatar.class)
                    .withDocumentClass(Document.class)
                    .find(and(eq("ownerId", player.getUid()), in("avatarId", ids),
                            or(eq("trialAvatarId", 0), exists("trialAvatarId", false))))
                    .projection(include("avatarId", "level", "costume"));
            for (var row : rows) {
                int id = number(row, "avatarId", 0);
                found.putIfAbsent(id, appearance(id, number(row, "level", 1), number(row, "costume", 0)));
            }
        }
        return ids.stream().map(found::get).filter(Objects::nonNull).toList();
    }

    private static SocialShowAvatarInfo appearance(int id, int level, int costume) {
        return SocialShowAvatarInfo.newBuilder().setAvatarId(id).setLevel(Math.max(1, level))
                .setCostumeId(Math.max(0, costume)).build();
    }

    private static int number(Document row, String field, int fallback) {
        if (!(row.get(field) instanceof Number value)) return fallback;
        long n = value.longValue();
        return n >= 0 && n <= Integer.MAX_VALUE ? (int) n : fallback;
    }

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
            int uid = number(row, "_id", 0);
            if (!uids.contains(uid) || uid <= 0) continue;
            var cosmetics = row.get("profileCosmetics") instanceof Document saved ? saved : null;
            var portrait = ProfileCosmetics.toProto(
                    number(row, "headImage", 0),
                    cosmetics == null ? 0 : number(cosmetics, "pictureId", 0),
                    cosmetics == null ? 0 : number(cosmetics, "frameId", 0));
            found.put(uid, card(uid,
                    row.get("nickname") instanceof String name ? name : "",
                    row.get("signature") instanceof String text ? text : "",
                    number(row, "nameCardId", 210001), portrait));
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
