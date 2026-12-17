package emu.grasscutter.server.packet.send;

import emu.grasscutter.BuildConfig;
import emu.grasscutter.game.avatar.Avatar;
import emu.grasscutter.game.inventory.GameItem;
import emu.grasscutter.game.props.ActionReason;
import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.AddNoGachaAvatarCardNotifyOuterClass.AddNoGachaAvatarCardNotify;
import emu.grasscutter.net.proto.AddNoGachaAvatarCardTransferItemOuterClass.AddNoGachaAvatarCardTransferItem;

import java.util.List;

public class PacketAddNoGachaAvatarCardNotify extends BasePacket {

    public PacketAddNoGachaAvatarCardNotify(Avatar avatar, ActionReason reason) {
        this(avatar, reason, List.of());
    }

    public PacketAddNoGachaAvatarCardNotify(
            Avatar avatar, ActionReason reason, List<AddNoGachaAvatarCardTransferItem> transfers) {
        super(PacketOpcodes.AddNoGachaAvatarCardNotify, true);

        var proto = AddNoGachaAvatarCardNotify.newBuilder()
                .setAvatarId(avatar.getAvatarId())
                .setReason(reason.getValue())
                .setItemId(1000 + (avatar.getAvatarId() % 10000000))
                .setIsTransferToItem(!transfers.isEmpty())
                .addAllTransferItemList(transfers);
        finish(proto, avatar.getLevel(), avatar.getPromoteLevel());
    }

    public PacketAddNoGachaAvatarCardNotify(int avatarId, ActionReason reason, GameItem item) {
        super(PacketOpcodes.AddNoGachaAvatarCardNotify, true);

        var proto = AddNoGachaAvatarCardNotify.newBuilder()
                .setAvatarId(avatarId)
                .setReason(reason.getValue())
                .setItemId(item.getItemId());
        finish(proto, 1, 0);
    }

    private void finish(AddNoGachaAvatarCardNotify.Builder card, int level, int promoteLevel) {
        // AvatarAddNotify already carries the levels. The extra 7.2 card slots are ambiguous.
        if (!BuildConfig.VERSION.equals("7.2.0"))
            card.setInitialLevel(level).setInitialPromoteLevel(promoteLevel);
        setData(card.build());
    }
}
