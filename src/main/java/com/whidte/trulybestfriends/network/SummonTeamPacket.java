package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.compat.ModularGolemsCompat;
import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.io.File;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** 客户端 → 服务端：召唤某一阵型队伍中所有可召唤的成员。 */
public record SummonTeamPacket(int colorIndex) implements CustomPacketPayload {
    public static final Type<SummonTeamPacket> TYPE = PacketSupport.type("summon_team");
    public static final StreamCodec<FriendlyByteBuf, SummonTeamPacket> STREAM_CODEC =
            PacketSupport.varIntCodec(SummonTeamPacket::colorIndex, SummonTeamPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SummonTeamPacket packet, IPayloadContext context) {
        PacketSupport.onServer(context, player -> {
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
                        RecallPetPacket.handleWithoutRideSwap(uuid, context);
                    } else {
                        TeleportPetToPlayerPacket.handleWithoutRideSwap(uuid, context);
                    }
                }
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to summon team {} for {}: {}",
                        color, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
