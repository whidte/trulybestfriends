package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;

public record DeletePetDataPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<DeletePetDataPacket> TYPE = PacketSupport.type("delete_pet_data");
    public static final StreamCodec<FriendlyByteBuf, DeletePetDataPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(DeletePetDataPacket::petUuid, DeletePetDataPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(DeletePetDataPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> {
            if (trulybestfriends.deletePetData(player, packet.petUuid)) {
                SyncPetDataPacket.forgetAndDelete(player, packet.petUuid);
            }
        });
    }
}
