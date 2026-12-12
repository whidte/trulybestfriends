package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** 将已收回至 TBF 空间的傀儡转换为 {@code GolemHolder} 物品发还给玩家。 */
public class ConvertRecalledGolemToItemPacket {
    private final UUID petUuid;

    public ConvertRecalledGolemToItemPacket(UUID petUuid) {
        this.petUuid = petUuid;
    }

    public static void encode(ConvertRecalledGolemToItemPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static ConvertRecalledGolemToItemPacket decode(FriendlyByteBuf buf) {
        return new ConvertRecalledGolemToItemPacket(buf.readUUID());
    }

    public static void handle(ConvertRecalledGolemToItemPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                ModularGolemsCompat.convertRecalledGolemToItem(player, packet.petUuid);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
