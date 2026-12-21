package com.whidte.trulybestfriends.network;

import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/** 网络数据包共享的服务端分发工具（包私有）。 */
final class PacketSupport {
    private PacketSupport() {}

    static void onServer(Supplier<NetworkEvent.Context> ctx, Consumer<ServerPlayer> action) {
        NetworkEvent.Context context = ctx.get();
        context.enqueueWork(() -> {
            ServerPlayer player = context.getSender();
            if (player != null) action.accept(player);
        });
        context.setPacketHandled(true);
    }
}
