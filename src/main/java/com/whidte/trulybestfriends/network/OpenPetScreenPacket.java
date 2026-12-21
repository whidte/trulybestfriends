package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;

/** 服务端 → 客户端：打开宠物标签页并选中指定宠物。 */
public record OpenPetScreenPacket(UUID petUuid) {
    public static void encode(OpenPetScreenPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static OpenPetScreenPacket decode(FriendlyByteBuf buf) { return new OpenPetScreenPacket(buf.readUUID()); }

    public static void send(ServerPlayer player, UUID petUuid) {
        trulybestfriends.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new OpenPetScreenPacket(petUuid));
    }

    public UUID getPetUuid() { return petUuid; }
}
