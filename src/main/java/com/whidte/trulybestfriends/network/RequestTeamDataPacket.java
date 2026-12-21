package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：请求当前的阵型队伍数据。 */
public record RequestTeamDataPacket() {
    public static void encode(RequestTeamDataPacket packet, FriendlyByteBuf buf) {}
    public static RequestTeamDataPacket decode(FriendlyByteBuf buf) { return new RequestTeamDataPacket(); }

    public static void handle(RequestTeamDataPacket packet, Supplier<NetworkEvent.Context> ctx) {
        TeamDataPacket.handleAndReply(ctx, "load", PetTeamData::teamData);
    }
}
