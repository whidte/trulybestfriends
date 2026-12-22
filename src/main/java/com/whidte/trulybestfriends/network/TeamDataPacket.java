package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

import java.nio.file.Path;

/** 服务端 → 客户端：完整且规范化的阵型队伍数据（颜色 → 带编号的成员槽位）。 */
public record TeamDataPacket(CompoundTag teamData) {
    public static void encode(TeamDataPacket packet, FriendlyByteBuf buf) { buf.writeNbt(packet.teamData); }
    public static TeamDataPacket decode(FriendlyByteBuf buf) { return new TeamDataPacket(buf.readNbt()); }

    public static void sendToPlayer(ServerPlayer player, CompoundTag teamData) {
        TrulyNetwork.sendToClient(player, new TeamDataPacket(teamData));
    }

    @FunctionalInterface
    interface TeamAction {
        CompoundTag apply(Path ownerDir) throws Exception;
    }

    static void handleAndReply(PacketContext ctx, String failureAction, TeamAction action) {
        PacketSupport.onServer(ctx, player -> {
            try {
                sendToPlayer(player, action.apply(PetIOUtil.getOwnerDir(player)));
            } catch (Exception e) {
                trulybestfriends.LOGGER.error("Failed to {} team data for {}: {}",
                        failureAction, player.getGameProfile().getName(), e.getMessage());
            }
        });
    }
}
