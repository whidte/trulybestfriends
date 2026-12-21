package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.UUID;

/** 服务端 → 客户端：在传送之后同步 Sable SubLevel 追踪状态。 */
public record SableSubLevelSyncPacket(UUID subLevelId, double worldX, double worldY, double worldZ)
        implements CustomPacketPayload {
    public static final Type<SableSubLevelSyncPacket> TYPE = PacketSupport.type("sable_sublevel_sync");
    public static final StreamCodec<FriendlyByteBuf, SableSubLevelSyncPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeBoolean(packet.subLevelId != null);
                if (packet.subLevelId != null) buf.writeUUID(packet.subLevelId);
                buf.writeDouble(packet.worldX);
                buf.writeDouble(packet.worldY);
                buf.writeDouble(packet.worldZ);
            },
            buf -> new SableSubLevelSyncPacket(buf.readBoolean() ? buf.readUUID() : null,
                    buf.readDouble(), buf.readDouble(), buf.readDouble()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public UUID getSubLevelId() { return subLevelId; }
    public double getWorldX() { return worldX; }
    public double getWorldY() { return worldY; }
    public double getWorldZ() { return worldZ; }
}
