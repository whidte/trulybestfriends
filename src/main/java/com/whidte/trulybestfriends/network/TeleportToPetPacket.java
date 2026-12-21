package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端请求传送到宠物最后已知的位置。 */
public record TeleportToPetPacket(String dimKey, double x, double y, double z) {
    public static void encode(TeleportToPetPacket packet, FriendlyByteBuf buf) {
        buf.writeUtf(packet.dimKey);
        buf.writeDouble(packet.x);
        buf.writeDouble(packet.y);
        buf.writeDouble(packet.z);
    }

    public static TeleportToPetPacket decode(FriendlyByteBuf buf) {
        return new TeleportToPetPacket(buf.readUtf(), buf.readDouble(), buf.readDouble(), buf.readDouble());
    }

    public static void handle(TeleportToPetPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> {
            if (!player.hasPermissions(2) || !player.isCreative()) return;
            if (!Double.isFinite(packet.x) || !Double.isFinite(packet.y) || !Double.isFinite(packet.z)) return;
            ServerLevel targetLevel = PetIOUtil.getLevel(player.server, packet.dimKey);
            if (targetLevel == null) return;
            player.teleportTo(targetLevel, packet.x, packet.y, packet.z, player.getYRot(), player.getXRot());
            player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
        });
    }
}
