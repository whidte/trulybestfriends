package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** 客户端 → 服务端：持久化最近一次通过轮盘召唤的成员。 */
public record SetLastSummonPacket(int colorIndex, int slot) {
    public static void encode(SetLastSummonPacket packet, FriendlyByteBuf buf) {
        buf.writeVarInt(packet.colorIndex);
        buf.writeVarInt(packet.slot);
    }

    public static SetLastSummonPacket decode(FriendlyByteBuf buf) {
        return new SetLastSummonPacket(buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(SetLastSummonPacket packet, Supplier<NetworkEvent.Context> ctx) {
        TeamDataPacket.handleAndReply(ctx, "persist last summon for",
                ownerDir -> PetTeamData.setLastSummon(ownerDir, PetTeamData.colorAt(packet.colorIndex), packet.slot));
    }
}
