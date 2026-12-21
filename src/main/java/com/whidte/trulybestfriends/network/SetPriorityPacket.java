package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.io.File;
import java.util.UUID;
import java.util.function.Supplier;

/** 客户端 → 服务端：设置宠物的 Priority 字段并同步回客户端。 */
public record SetPriorityPacket(UUID petUuid, int priority) {
    public static void encode(SetPriorityPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
        buf.writeVarInt(packet.priority);
    }

    public static SetPriorityPacket decode(FriendlyByteBuf buf) {
        return new SetPriorityPacket(buf.readUUID(), buf.readVarInt());
    }

    public static void handle(SetPriorityPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> {
            int priority = PetIOUtil.clampPriority(packet.priority);
            File nbtFile = PetIOUtil.getOwnerDir(player).resolve(packet.petUuid + ".nbt").toFile();
            if (!nbtFile.exists()) {
                SyncPetDataPacket.forgetAndDelete(player, packet.petUuid);
                return;
            }
            try {
                CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
                nbt.putInt("Priority", priority);
                NbtFileIO.writeCompressed(nbt, nbtFile);
                RequestPetDataPacket.syncStoredPetToPlayer(player, packet.petUuid, nbt);
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to update priority for {}: {}", packet.petUuid, e.getMessage());
            }
        });
    }
}
