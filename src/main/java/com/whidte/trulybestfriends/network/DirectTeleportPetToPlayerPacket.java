package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 以常规方式传送一只已释放的宠物，不尝试骑乘交换。 */
public record DirectTeleportPetToPlayerPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<DirectTeleportPetToPlayerPacket> TYPE = PacketSupport.type("direct_teleport_pet_to_player");
    public static final StreamCodec<FriendlyByteBuf, DirectTeleportPetToPlayerPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(DirectTeleportPetToPlayerPacket::petUuid, DirectTeleportPetToPlayerPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(DirectTeleportPetToPlayerPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static DirectTeleportPetToPlayerPacket decode(FriendlyByteBuf buf) {
        return new DirectTeleportPetToPlayerPacket(buf.readUUID());
    }

    public static void handle(DirectTeleportPetToPlayerPacket packet, IPayloadContext context) {
        TeleportPetToPlayerPacket.handleWithoutRideSwap(packet.petUuid, context);
    }
}
