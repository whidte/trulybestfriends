package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.io.File;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/** 客户端 → 服务端：召唤某一阵型队伍中所有可召唤的成员。 */
public record SummonTeamPacket(int colorIndex) {
    public static void encode(SummonTeamPacket packet, FriendlyByteBuf buf) { buf.writeVarInt(packet.colorIndex); }
    public static SummonTeamPacket decode(FriendlyByteBuf buf) { return new SummonTeamPacket(buf.readVarInt()); }

    public static void handle(SummonTeamPacket packet, Supplier<NetworkEvent.Context> ctx) {
        PacketSupport.onServer(ctx, player -> {
            String color = PetTeamData.colorAt(packet.colorIndex);
            Path ownerDir = PetIOUtil.getOwnerDir(player);
            try {
                CompoundTag data = PetTeamData.teamData(ownerDir);
                Set<UUID> releasedBoundGroups = new HashSet<>();
                for (UUID uuid : PetTeamData.memberUuids(data, color)) {
                    File nbtFile = ownerDir.resolve(uuid + ".nbt").toFile();
                    if (!nbtFile.exists()) continue;
                    CompoundTag nbt = NbtFileIO.readCompressed(nbtFile);
                    if (PetDeathState.isDeadSnapshot(nbt)) continue;
                    boolean itemForm = ModularGolemsCompat.isItemForm(nbt);
                    boolean recalled = nbt.getBoolean("Recalled");
                    if (!recalled && !itemForm && (!nbt.contains("Pos") || !nbt.contains("Dimension"))) continue;
                    if (recalled && BoundRecallGroup.isBoundRecalled(nbt)) {
                        UUID groupId = BoundRecallGroup.getGroupId(nbt);
                        if (groupId != null && !releasedBoundGroups.add(groupId)) continue;
                    }
                    if (recalled || itemForm) {
                        RecallPetPacket.handleWithoutRideSwap(uuid, ctx);
                    } else {
                        TeleportPetToPlayerPacket.handleWithoutRideSwap(uuid, ctx);
                    }
                }
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to summon team {} for {}: {}",
                        color, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
