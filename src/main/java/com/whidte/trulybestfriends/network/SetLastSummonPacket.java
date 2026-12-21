package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** 客户端 → 服务端：持久化最近一次通过轮盘召唤的成员。 */
public record SetLastSummonPacket(int colorIndex, int slot) implements CustomPacketPayload {
    public static final Type<SetLastSummonPacket> TYPE = PacketSupport.type("set_last_summon");
    public static final StreamCodec<FriendlyByteBuf, SetLastSummonPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> { buf.writeVarInt(packet.colorIndex); buf.writeVarInt(packet.slot); },
            buf -> new SetLastSummonPacket(buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }

    public static void handle(SetLastSummonPacket packet, IPayloadContext context) {
        TeamDataPacket.handleAndReply(context, "persist last summon for",
                ownerDir -> PetTeamData.setLastSummon(ownerDir, PetTeamData.colorAt(packet.colorIndex), packet.slot));
    }
}
