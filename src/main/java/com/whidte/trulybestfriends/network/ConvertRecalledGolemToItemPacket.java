package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** 将已收回至 TBF 空间的傀儡转换为 {@code GolemHolder} 物品发还给玩家。 */
public record ConvertRecalledGolemToItemPacket(UUID petUuid) {
    public static void encode(ConvertRecalledGolemToItemPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static ConvertRecalledGolemToItemPacket decode(FriendlyByteBuf buf) { return new ConvertRecalledGolemToItemPacket(buf.readUUID()); }

    public static void handle(ConvertRecalledGolemToItemPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> ModularGolemsCompat.convertRecalledGolemToItem(player, packet.petUuid));
    }
}
