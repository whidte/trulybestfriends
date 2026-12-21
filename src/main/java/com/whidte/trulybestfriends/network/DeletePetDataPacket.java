package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

public record DeletePetDataPacket(UUID petUuid) {
    public static void encode(DeletePetDataPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static DeletePetDataPacket decode(FriendlyByteBuf buf) { return new DeletePetDataPacket(buf.readUUID()); }

    public static void handle(DeletePetDataPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> {
            if (trulybestfriends.deletePetData(player, packet.petUuid)) {
                SyncPetDataPacket.forgetAndDelete(player, packet.petUuid);
            }
        });
    }
}
