package emu.grasscutter.server.packet.recv;

import emu.grasscutter.game.dungeons.fallback.MissingDomainFallbackManager;
import emu.grasscutter.game.entity.EntityGadget;
import emu.grasscutter.game.entity.gadget.GadgetWorktop;
import emu.grasscutter.game.player.Player;
import emu.grasscutter.game.quest.enums.QuestContent;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.RetcodeOuterClass.Retcode;
import emu.grasscutter.net.proto.SelectWorktopOptionReqOuterClass.SelectWorktopOptionReq;
import emu.grasscutter.scripts.constants.EventType;
import emu.grasscutter.scripts.data.ScriptArgs;
import emu.grasscutter.server.game.GameSession;
import emu.grasscutter.server.packet.send.PacketSelectWorktopOptionRsp;

@Opcodes(PacketOpcodes.SelectWorktopOptionReq)
public class HandlerSelectWorktopOptionReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        SelectWorktopOptionReq req = SelectWorktopOptionReq.parseFrom(payload);

        var result = Retcode.RET_SVR_ERROR;
        try {
            result = select(session.getPlayer(), req);
        } finally {
            session.send(new PacketSelectWorktopOptionRsp(req.getGadgetEntityId(), req.getOptionId(), result));
        }
    }

    private static Retcode select(Player player, SelectWorktopOptionReq req) {
        var scene = player.getScene();
        if (scene == null || player.getWorld() != scene.getWorld()
                || scene.getPlayers().stream().noneMatch(member -> member == player)) {
            return Retcode.RET_GADGET_NOT_INTERACTIVE;
        }
        var entity = scene.getEntityById(req.getGadgetEntityId());
        if (!(entity instanceof EntityGadget gadget) || gadget.getScene() != scene || !gadget.isAlive()) {
            return Retcode.RET_GADGET_NOT_EXIST;
        }
        if (!(gadget.getContent() instanceof GadgetWorktop worktop)) {
            return Retcode.RET_GADGET_NOT_INTERACTIVE;
        }

        int option = req.getOptionId();
        if (!worktop.getWorktopOptions().contains(option)) return Retcode.RET_WORKTOP_OPTION_NOT_EXIST;
        if (!scene.getDungeonChallengeEntry().select(player, gadget, option)) {
            return Retcode.RET_GADGET_NOT_INTERACTIVE;
        }

        scene.selectWorktopOptionWith(req);
        scene.getScriptManager().callEvent(new ScriptArgs(
                gadget.getGroupId(), EventType.EVENT_SELECT_OPTION, gadget.getConfigId(), option));
        player.getQuestManager().queueEvent(
                QuestContent.QUEST_CONTENT_WORKTOP_SELECT, gadget.getConfigId(), option);
        MissingDomainFallbackManager.handleSelectWorktopOption(scene, gadget, option);
        return Retcode.RET_SUCC;
    }
}
