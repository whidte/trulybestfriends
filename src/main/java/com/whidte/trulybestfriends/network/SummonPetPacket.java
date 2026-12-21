package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.io.File;
import java.util.UUID;
import java.util.function.Supplier;

/** 通过与宠物界面召唤按钮相同的路径召唤一只已追踪的宠物。 */
public record SummonPetPacket(UUID petUuid) {
    public static void encode(SummonPetPacket packet, FriendlyByteBuf buf) { buf.writeUUID(packet.petUuid); }
    public static SummonPetPacket decode(FriendlyByteBuf buf) { return new SummonPetPacket(buf.readUUID()); }

    public static void handle(SummonPetPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> {
            File nbtFile = PetIOUtil.getOwnerDir(player).resolve(packet.petUuid + ".nbt").toFile();
            if (!nbtFile.exists()) return;
            try {
                CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
                if (PetDeathState.isDeadSnapshot(nbt)) return;
                if (nbt.getBoolean("Recalled") || ModularGolemsCompat.isItemForm(nbt)) {
                    RecallPetPacket.handle(new RecallPetPacket(packet.petUuid), ctx);
                } else {
                    TeleportPetToPlayerPacket.handle(new TeleportPetToPlayerPacket(packet.petUuid), ctx);
                }
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to summon pet {} for {}: {}",
                        packet.petUuid, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
