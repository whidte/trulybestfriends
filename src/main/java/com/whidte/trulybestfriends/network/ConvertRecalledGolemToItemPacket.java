package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 将已收回至 TBF 空间的傀儡转换为 {@code GolemHolder} 物品发还给玩家。 */
public class ConvertRecalledGolemToItemPacket implements CustomPacketPayload {
    public static final Type<ConvertRecalledGolemToItemPacket> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(trulybestfriends.MODID, "convert_recalled_golem_to_item"));
    public static final StreamCodec<FriendlyByteBuf, ConvertRecalledGolemToItemPacket> STREAM_CODEC =
            StreamCodec.of((buf, packet) -> encode(packet, buf), ConvertRecalledGolemToItemPacket::decode);

    private final UUID petUuid;

    public ConvertRecalledGolemToItemPacket(UUID petUuid) {
        this.petUuid = petUuid;
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(ConvertRecalledGolemToItemPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static ConvertRecalledGolemToItemPacket decode(FriendlyByteBuf buf) {
        return new ConvertRecalledGolemToItemPacket(buf.readUUID());
    }

    public static void handle(ConvertRecalledGolemToItemPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) {
                ModularGolemsCompat.convertRecalledGolemToItem(player, packet.petUuid);
            }
        });
    }
}
