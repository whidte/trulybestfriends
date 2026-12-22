package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

public record HealPetPacket(UUID petUuid, boolean advanced) {
    public static void encode(HealPetPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
        buf.writeBoolean(packet.advanced);
    }

    public static HealPetPacket decode(FriendlyByteBuf buf) {
        return new HealPetPacket(buf.readUUID(), buf.readBoolean());
    }

    public static void handle(HealPetPacket packet, PacketContext ctx) {
        PacketSupport.onServer(ctx, player -> PetHealingManager.activate(player, packet.petUuid, packet.advanced));
    }
}
