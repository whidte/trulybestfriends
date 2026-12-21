package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** 服务端 → 客户端：在坐标显示位置处展示 3 秒的瞬时警告。 */
public record PetWarningPacket(int warningType, UUID petUuid) implements CustomPacketPayload {
    public static final Type<PetWarningPacket> TYPE = PacketSupport.type("pet_warning");
    public static final StreamCodec<FriendlyByteBuf, PetWarningPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> { buf.writeVarInt(packet.warningType); buf.writeUUID(packet.petUuid); },
            buf -> new PetWarningPacket(buf.readVarInt(), buf.readUUID()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, int type, UUID petUuid) {
        PacketDistributor.sendToPlayer(player, new PetWarningPacket(type, petUuid));
    }

    public int getType() { return warningType; }
    public UUID getPetUuid() { return petUuid; }
}
