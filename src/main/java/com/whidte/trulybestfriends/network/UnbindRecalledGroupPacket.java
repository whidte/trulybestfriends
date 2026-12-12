package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 客户端 -> 服务端：解除某只已绑定收回宠物所属整组的绑定关系。 */
public class UnbindRecalledGroupPacket implements CustomPacketPayload {
    public static final Type<UnbindRecalledGroupPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(trulybestfriends.MODID, "unbind_recalled_group"));
    public static final StreamCodec<FriendlyByteBuf, UnbindRecalledGroupPacket> STREAM_CODEC =
            StreamCodec.of((buf, packet) -> encode(packet, buf), UnbindRecalledGroupPacket::decode);

    private final UUID petUuid;

    public UnbindRecalledGroupPacket(UUID petUuid) {
        this.petUuid = petUuid;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(UnbindRecalledGroupPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static UnbindRecalledGroupPacket decode(FriendlyByteBuf buf) {
        return new UnbindRecalledGroupPacket(buf.readUUID());
    }

    public static void handle(UnbindRecalledGroupPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                BoundRecallGroup.unbindGroup(player, packet.petUuid);
            }
        });
    }
}
