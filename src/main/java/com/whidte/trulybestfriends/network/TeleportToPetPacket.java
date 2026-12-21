package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.SableCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 客户端请求传送到宠物最后已知的位置（支持 Sable SubLevel 投影与同步）。 */
public record TeleportToPetPacket(String dimKey, double x, double y, double z, UUID subLevelId)
        implements CustomPacketPayload {
    public static final Type<TeleportToPetPacket> TYPE = PacketSupport.type("teleport_to_pet");
    public static final StreamCodec<FriendlyByteBuf, TeleportToPetPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeUtf(packet.dimKey);
                buf.writeDouble(packet.x);
                buf.writeDouble(packet.y);
                buf.writeDouble(packet.z);
                buf.writeBoolean(packet.subLevelId != null);
                if (packet.subLevelId != null) buf.writeUUID(packet.subLevelId);
            },
            buf -> new TeleportToPetPacket(buf.readUtf(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readBoolean() ? buf.readUUID() : null));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(TeleportToPetPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> {
            if (!player.hasPermissions(2) || !player.isCreative()) return;
            if (!Double.isFinite(packet.x) || !Double.isFinite(packet.y) || !Double.isFinite(packet.z)) return;
            ServerLevel targetLevel = PetIOUtil.getLevel(player.server, packet.dimKey);
            if (targetLevel == null) return;

            double targetX = packet.x, targetY = packet.y, targetZ = packet.z;
            if (SableCompat.isLoaded() && packet.subLevelId != null) {
                Vec3 worldPos = SableCompat.projectToWorld(targetLevel, new Vec3(packet.x, packet.y, packet.z));
                if (worldPos != null) {
                    targetX = worldPos.x;
                    targetY = worldPos.y;
                    targetZ = worldPos.z;
                }
            }
            if (!Double.isFinite(targetX) || !Double.isFinite(targetY) || !Double.isFinite(targetZ)) return;

            player.teleportTo(targetLevel, targetX, targetY, targetZ, player.getYRot(), player.getXRot());
            player.playNotifySound(SoundEvents.ENDERMAN_TELEPORT, SoundSource.PLAYERS, 0.5f, 1.0f);
            if (SableCompat.isLoaded() && packet.subLevelId != null) {
                PacketDistributor.sendToPlayer(player,
                        new SableSubLevelSyncPacket(packet.subLevelId, targetX, targetY, targetZ));
            }
        });
    }
}
