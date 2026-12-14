package emu.grasscutter.server.packet.recv;

import emu.grasscutter.net.packet.*;
import emu.grasscutter.net.proto.GetWidgetQuickSlotListRspOuterClass.GetWidgetQuickSlotListRsp;
import emu.grasscutter.net.proto.WidgetSlotTagOuterClass.WidgetSlotTag;
import emu.grasscutter.server.game.GameSession;

@Opcodes(PacketOpcodes.GetWidgetQuickSlotListReq)
public class HandlerGetWidgetQuickSlotListReq extends PacketHandler {

    @Override
    public void handle(GameSession session, byte[] header, byte[] payload) throws Exception {
        var data = GetWidgetQuickSlotListRsp.newBuilder();
        for (var slot : session.getPlayer().getWidgets().slots()) {
            if (slot.getIsActive() && slot.getTag() == WidgetSlotTag.WidgetSlotTag_WIDGET_SLOT_QUICK_USE) {
                data.addMaterialIdList(slot.getMaterialId());
            }
        }
        var packet = new BasePacket(PacketOpcodes.GetWidgetQuickSlotListRsp);
        packet.setData(data);
        session.send(packet);
    }
}
