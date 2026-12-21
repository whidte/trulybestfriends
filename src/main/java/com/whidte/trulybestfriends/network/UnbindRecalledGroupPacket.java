package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 客户端 -> 服务端：解除某只已绑定收回宠物所属整组的绑定关系。 */
public record UnbindRecalledGroupPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<UnbindRecalledGroupPacket> TYPE = PacketSupport.type("unbind_recalled_group");
    public static final StreamCodec<FriendlyByteBuf, UnbindRecalledGroupPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(UnbindRecalledGroupPacket::petUuid, UnbindRecalledGroupPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(UnbindRecalledGroupPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> BoundRecallGroup.unbindGroup(player, packet.petUuid));
    }
}
