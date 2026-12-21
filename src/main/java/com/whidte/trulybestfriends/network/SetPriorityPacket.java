package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.File;
import java.util.UUID;

/** 客户端 → 服务端：设置宠物的 Priority 字段并同步回客户端。 */
public record SetPriorityPacket(UUID petUuid, int priority) implements CustomPacketPayload {
    public static final Type<SetPriorityPacket> TYPE = PacketSupport.type("set_priority");
    public static final StreamCodec<FriendlyByteBuf, SetPriorityPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> { buf.writeUUID(packet.petUuid); buf.writeVarInt(packet.priority); },
            buf -> new SetPriorityPacket(buf.readUUID(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SetPriorityPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> {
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
