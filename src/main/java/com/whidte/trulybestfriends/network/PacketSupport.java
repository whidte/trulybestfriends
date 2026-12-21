package com.whidte.trulybestfriends.network;

import com.whidte.trulybestfriends.trulybestfriends;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

/** 网络数据包共享的类型、编解码器与服务端分发工具（包私有）。 */
final class PacketSupport {
    private PacketSupport() {}

    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String path) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(trulybestfriends.MODID, path));
    }

    static <T> StreamCodec<FriendlyByteBuf, T> uuidCodec(Function<T, UUID> getter, Function<UUID, T> factory) {
        return StreamCodec.of((buf, packet) -> buf.writeUUID(getter.apply(packet)), buf -> factory.apply(buf.readUUID()));
    }

    static <T> StreamCodec<FriendlyByteBuf, T> varIntCodec(ToIntFunction<T> getter, IntFunction<T> factory) {
        return StreamCodec.of((buf, packet) -> buf.writeVarInt(getter.applyAsInt(packet)), buf -> factory.apply(buf.readVarInt()));
    }

    static <T> StreamCodec<FriendlyByteBuf, T> emptyCodec(Supplier<T> factory) {
        return StreamCodec.of((buf, packet) -> {}, buf -> factory.get());
    }

    static void onServer(IPayloadContext context, Consumer<ServerPlayer> action) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player) action.accept(player);
        });
    }
}
