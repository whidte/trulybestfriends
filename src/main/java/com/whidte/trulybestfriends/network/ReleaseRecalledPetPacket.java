package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

/** 释放一只已收回的宠物，不尝试骑乘交换。 */
public record ReleaseRecalledPetPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<ReleaseRecalledPetPacket> TYPE = PacketSupport.type("release_recalled_pet");
    public static final StreamCodec<FriendlyByteBuf, ReleaseRecalledPetPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(ReleaseRecalledPetPacket::petUuid, ReleaseRecalledPetPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void encode(ReleaseRecalledPetPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static ReleaseRecalledPetPacket decode(FriendlyByteBuf buf) {
        return new ReleaseRecalledPetPacket(buf.readUUID());
    }

    public static void handle(ReleaseRecalledPetPacket packet, IPayloadContext context) {
        RecallPetPacket.handleWithoutRideSwap(packet.petUuid, context);
    }
}
