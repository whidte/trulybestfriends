package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 将已收回至 TBF 空间的傀儡转换为 {@code GolemHolder} 物品发还给玩家。 */
public record ConvertRecalledGolemToItemPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<ConvertRecalledGolemToItemPacket> TYPE = PacketSupport.type("convert_recalled_golem_to_item");
    public static final StreamCodec<FriendlyByteBuf, ConvertRecalledGolemToItemPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(ConvertRecalledGolemToItemPacket::petUuid, ConvertRecalledGolemToItemPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(ConvertRecalledGolemToItemPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> ModularGolemsCompat.convertRecalledGolemToItem(player, packet.petUuid));
    }
}
