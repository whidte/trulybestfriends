package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.nio.file.Path;

/** 服务端 → 客户端：完整且规范化的阵型队伍数据（颜色 → 带编号的成员槽位）。 */
public record TeamDataPacket(CompoundTag teamData) implements CustomPacketPayload {
    public static final Type<TeamDataPacket> TYPE = PacketSupport.type("team_data");
    public static final StreamCodec<FriendlyByteBuf, TeamDataPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> buf.writeNbt(packet.teamData),
            buf -> new TeamDataPacket(buf.readNbt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void sendToPlayer(ServerPlayer player, CompoundTag teamData) {
        PacketDistributor.sendToPlayer(player, new TeamDataPacket(teamData));
    }

    @FunctionalInterface
    interface TeamAction {
        CompoundTag apply(Path ownerDir) throws Exception;
    }

    static void handleAndReply(IPayloadContext context, String failureAction, TeamAction action) {
        PacketSupport.onServer(context, player -> {
            try {
                sendToPlayer(player, action.apply(PetIOUtil.getOwnerDir(player)));
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to {} team data for {}: {}",
                        failureAction, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
