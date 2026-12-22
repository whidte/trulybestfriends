package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 客户端 -> 服务端：解除某只已绑定收回宠物所属整组的绑定关系。 */
public record UnbindRecalledGroupPacket(UUID petUuid) {
    public static void encode(UnbindRecalledGroupPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static UnbindRecalledGroupPacket decode(FriendlyByteBuf buf) { return new UnbindRecalledGroupPacket(buf.readUUID()); }

    public static void handle(UnbindRecalledGroupPacket packet, PacketContext ctx) {
        PacketSupport.onServer(ctx, player -> BoundRecallGroup.unbindGroup(player, packet.petUuid));
    }
}
