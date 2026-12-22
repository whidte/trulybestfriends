package com.whidte.trulybestfriends.network;

import net.minecraft.server.level.ServerPlayer;

import java.util.function.Consumer;

/** 网络数据包共享的服务端分发工具（包私有，Fabric 版）。 */
final class PacketSupport {
    private PacketSupport() {}

    static void onServer(PacketContext ctx, Consumer<ServerPlayer> action) {
        if (ctx != null && ctx.getSender() != null) {
            ServerPlayer player = ctx.getSender();
            ctx.enqueueWork(() -> action.accept(player));
        }
    }
}
