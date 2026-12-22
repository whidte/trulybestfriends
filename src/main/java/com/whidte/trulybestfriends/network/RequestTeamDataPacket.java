package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;


/** 客户端 → 服务端：请求当前的阵型队伍数据。 */
public record RequestTeamDataPacket() {
    public static void encode(RequestTeamDataPacket packet, FriendlyByteBuf buf) {}
    public static RequestTeamDataPacket decode(FriendlyByteBuf buf) { return new RequestTeamDataPacket(); }

    public static void handle(RequestTeamDataPacket packet, PacketContext ctx) {
        TeamDataPacket.handleAndReply(ctx, "load", PetTeamData::teamData);
    }
}
