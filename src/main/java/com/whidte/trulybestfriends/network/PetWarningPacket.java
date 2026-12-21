package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;

import java.util.UUID;

/** 服务端 → 客户端：在坐标显示位置处展示 3 秒的瞬时警告。 */
public record PetWarningPacket(int warningType, UUID petUuid) {
    public static void encode(PetWarningPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.warningType);
        buf.writeUUID(packet.petUuid);
    }

    public static PetWarningPacket decode(FriendlyByteBuf buf) {
        return new PetWarningPacket(buf.readVarInt(), buf.readUUID());
    }

    public static void send(ServerPlayer player, int type, UUID petUuid) {
        trulybestfriends.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new PetWarningPacket(type, petUuid));
    }

    public int getType() { return warningType; }
    public UUID getPetUuid() { return petUuid; }
}
