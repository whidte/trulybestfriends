package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;

import java.util.UUID;

/** 释放一只已收回的宠物，不尝试骑乘交换。 */
public record ReleaseRecalledPetPacket(UUID petUuid) {
    public static void encode(ReleaseRecalledPetPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static ReleaseRecalledPetPacket decode(FriendlyByteBuf buf) { return new ReleaseRecalledPetPacket(buf.readUUID()); }

    public static void handle(ReleaseRecalledPetPacket packet, PacketContext ctx) {
        RecallPetPacket.handleWithoutRideSwap(packet.petUuid, ctx);
    }
}
