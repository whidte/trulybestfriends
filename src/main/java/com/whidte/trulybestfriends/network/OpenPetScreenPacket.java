package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.UUID;

/** 服务端 → 客户端：打开宠物标签页并选中指定宠物。 */
public record OpenPetScreenPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<OpenPetScreenPacket> TYPE = PacketSupport.type("open_pet_screen");
    public static final StreamCodec<FriendlyByteBuf, OpenPetScreenPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(OpenPetScreenPacket::petUuid, OpenPetScreenPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void send(ServerPlayer player, UUID petUuid) {
        PacketDistributor.sendToPlayer(player, new OpenPetScreenPacket(petUuid));
    }

    public UUID getPetUuid() { return petUuid; }
}
