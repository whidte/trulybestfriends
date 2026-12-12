package com.whidte.trulybestfriends.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.UUID;
import java.util.function.Supplier;

/** 客户端 -> 服务端：解除某只已绑定收回宠物所属整组的绑定关系。 */
public class UnbindRecalledGroupPacket {
    private final UUID petUuid;

    public UnbindRecalledGroupPacket(UUID petUuid) {
        this.petUuid = petUuid;
    }

    public static void encode(UnbindRecalledGroupPacket packet, FriendlyByteBuf buf) {
        buf.writeUUID(packet.petUuid);
    }

    public static UnbindRecalledGroupPacket decode(FriendlyByteBuf buf) {
        return new UnbindRecalledGroupPacket(buf.readUUID());
    }

    public static void handle(UnbindRecalledGroupPacket packet, Supplier<NetworkEvent.Context> ctx) {
        ctx.get().enqueueWork(() -> {
            ServerPlayer player = ctx.get().getSender();
            if (player != null) {
                BoundRecallGroup.unbindGroup(player, packet.petUuid);
            }
        });
        ctx.get().setPacketHandled(true);
    }
}
