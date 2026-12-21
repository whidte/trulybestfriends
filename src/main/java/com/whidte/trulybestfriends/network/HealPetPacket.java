package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record HealPetPacket(UUID petUuid, boolean advanced) implements CustomPacketPayload {
    public static final Type<HealPetPacket> TYPE = PacketSupport.type("heal_pet");
    public static final StreamCodec<FriendlyByteBuf, HealPetPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> { buf.writeUUID(packet.petUuid); buf.writeBoolean(packet.advanced); },
            buf -> new HealPetPacket(buf.readUUID(), buf.readBoolean()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(HealPetPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> PetHealingManager.activate(player, packet.petUuid, packet.advanced));
    }
}
