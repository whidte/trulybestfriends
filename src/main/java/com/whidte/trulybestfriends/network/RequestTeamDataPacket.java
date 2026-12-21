package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 客户端 → 服务端：请求当前的阵型队伍数据。 */
public record RequestTeamDataPacket() implements CustomPacketPayload {
    public static final Type<RequestTeamDataPacket> TYPE = PacketSupport.type("request_team_data");
    public static final StreamCodec<FriendlyByteBuf, RequestTeamDataPacket> STREAM_CODEC =
            PacketSupport.emptyCodec(RequestTeamDataPacket::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(RequestTeamDataPacket packet, IPayloadContext context) {
        TeamDataPacket.handleAndReply(context, "load", PetTeamData::teamData);
    }
}
