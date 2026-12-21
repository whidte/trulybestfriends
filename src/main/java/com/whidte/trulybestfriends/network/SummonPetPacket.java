package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.File;
import java.util.UUID;

/** 通过与宠物界面召唤按钮相同的路径召唤一只已追踪的宠物。 */
public record SummonPetPacket(UUID petUuid) implements CustomPacketPayload {
    public static final Type<SummonPetPacket> TYPE = PacketSupport.type("summon_pet");
    public static final StreamCodec<FriendlyByteBuf, SummonPetPacket> STREAM_CODEC =
            PacketSupport.uuidCodec(SummonPetPacket::petUuid, SummonPetPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SummonPetPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> {
            File nbtFile = PetIOUtil.getOwnerDir(player).resolve(packet.petUuid + ".nbt").toFile();
            if (!nbtFile.exists()) return;
            try {
                CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
                if (PetDeathState.isDeadSnapshot(nbt)) return;
                if (nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt)) {
                    RecallPetPacket.handle(new RecallPetPacket(packet.petUuid), context);
                } else {
                    TeleportPetToPlayerPacket.handle(new TeleportPetToPlayerPacket(packet.petUuid), context);
                }
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to summon pet {} for {}: {}",
                        packet.petUuid, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
