package emu.grasscutter.server.packet.recv;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.Grasscutter;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.player.Player.SceneLoadState;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.EnterSceneDoneReqOuterClass.EnterSceneDoneReq;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.net.proto.*;
import emu.grasscutter.game.props.FightProperty;
import emu.grasscutter.net.proto.ChangeHpDebtsReasonOuterClass;
import emu.grasscutter.net.proto.PropChangeReasonOuterClass;
import emu.grasscutter.server.packet.send.PacketEntityFightPropChangeReasonNotify;
import emu.grasscutter.server.packet.send.PacketEntityFightPropUpdateNotify;
import emu.grasscutter.server.packet.send.*;
import java.util.List;

@Opcodes(PacketOpcodes.EnterSceneDoneReq)
public class HandlerEnterSceneDoneReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        EnterSceneDoneReq req = EnterSceneDoneReq.parseFrom(payload);

        var player = session.getPlayer();

        // Finished loading
        player.setSceneLoadState(SceneLoadState.LOADED);

        // Done

        session.send(new PacketPlayerTimeNotify(player)); // Probably not the right place

        // Spawn player in world
        player.getScene().spawnPlayer(player);
        if (BuildConfig.VERSION.equals("7.2.0")) {
            session.getSceneEntryHeading().begin(player.getTeamManager().getCurrentAvatarEntity());
            syncSpawnedTeam(player);
        }

        // Restore saved host placements before sending the current scene contents.
        if (player == player.getScene().getHost()
                && player.getScene().getSceneType()
                        == emu.grasscutter.game.props.SceneType.SCENE_WORLD) {
            try {
                player.getScene().getBuildingManager().restore(player);
            } catch (RuntimeException failure) {
                Grasscutter.getLogger()
                        .error("Could not restore scene buildings for UID {}", player.getUid(), failure);
            }
        }
        player.getScene().showOtherEntities(player);

        // Locations
        session.send(new PacketWorldPlayerLocationNotify(player.getWorld()));
        session.send(new PacketScenePlayerLocationNotify(player.getScene()));
        session.send(new PacketWorldPlayerRTTNotify(player.getWorld()));
        var avatarEntity = player.getTeamManager().getCurrentAvatarEntity();
        float currentHpDebts = avatarEntity.getFightProperty(FightProperty.FIGHT_PROP_CUR_HP_DEBTS);
        if (currentHpDebts > 0.0f) {
            avatarEntity.getWorld().broadcastPacket(new PacketEntityFightPropChangeReasonNotify(avatarEntity, FightProperty.FIGHT_PROP_CUR_HP_DEBTS, currentHpDebts, PropChangeReasonOuterClass.PropChangeReason.PropChangeReason_PROP_CHANGE_NONE, ChangeHpDebtsReasonOuterClass.ChangeHpDebtsReason.CHANGE_HP_DEBTS_REASON_CHANGE_HP_DEBTS_NONE));
        }
        // spawn NPC
        player.getScene().loadNpcForPlayerEnter(player);

        // notify client to load the npc for quest
        var questGroupSuites = player.getQuestManager().getSceneGroupSuite(player.getSceneId());

        player.getScene().loadGroupForQuest(questGroupSuites);
        Grasscutter.getLogger()
                .trace("Loaded Scene {} Quest(s) Groupsuite(s): {}", player.getSceneId(), questGroupSuites);
        session.send(new PacketGroupSuiteNotify(questGroupSuites));

        // Commission monsters live in dynamic groups exactly like the quest ones above, and nothing
        // else brings them in: generation only loads them when the player already happens to be
        // standing in Teyvat with a live scene, which is never true at login. Without this the
        // commission is issued and tracked but its monsters never spawn.
        var dailyTaskManager = player.getDailyTaskManager();
        if (dailyTaskManager != null) {
            dailyTaskManager.loadActiveGroups(player.getScene());
        }

        // Reset timer for sending player locations
        player.resetSendPlayerLocTime();

        emu.grasscutter.game.tps.TpsWeaponSystem.sendSceneAmmunition(player);
        player.getAbilityManager().getSharedCooldown().synchronize();
        player.getAbilityManager().getSkillCooldown().synchronize();

        // Rsp
        session.send(new PacketEnterSceneDoneRsp(player));
    }

    private static void syncSpawnedTeam(Player player) {
        // spawnPlayer may restore a non-positive current HP. Publish the post-spawn values,
        // using roster GUIDs for avatar updates and the spawned entity ID for HP.
        var team = player.getTeamManager();
        var current = team.getCurrentAvatarEntity();
        player.sendPacket(new PacketAvatarTeamUpdateNotify(player));
        for (var member : team.getActiveTeamSnapshot()) {
            player.sendPacket(new PacketAvatarPropNotify(member.getAvatar()));
            player.sendPacket(new PacketAvatarFightPropNotify(member.getAvatar()));
        }
        player.sendPacket(new PacketEntityFightPropUpdateNotify(
                current,
                List.of(FightProperty.FIGHT_PROP_CUR_HP, FightProperty.FIGHT_PROP_MAX_HP,
                        FightProperty.FIGHT_PROP_CUR_ATTACK, FightProperty.FIGHT_PROP_CUR_DEFENSE)));
    }
}
