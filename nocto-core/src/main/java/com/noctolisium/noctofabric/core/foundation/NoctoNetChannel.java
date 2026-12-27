package com.noctolisium.noctofabric.core.foundation;

import com.noctolisium.noctofabricapi.networking.NoctoNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.function.BiConsumer;

/**
 * Единый сетевой фасад ядра NoctoFabric поверх собственного транспорта NoctoFabricAPI (NoctoNetworking).
 */
public final class NoctoNetChannel {
    private NoctoNetChannel() {}

    public static <T extends CustomPacketPayload> void registerS2C(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec
    ) {
        NoctoNetworking.registerS2C(type, codec);
    }

    public static <T extends CustomPacketPayload> void registerC2S(
            CustomPacketPayload.Type<T> type,
            StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
            BiConsumer<T, ServerPlayer> handler
    ) {
        NoctoNetworking.registerC2S(type, codec, handler);
    }

    public static <T extends CustomPacketPayload> void sendToPlayer(ServerPlayer player, T payload) {
        NoctoNetworking.sendToPlayer(player, payload);
    }

    public static <T extends CustomPacketPayload> void broadcast(MinecraftServer server, T payload) {
        NoctoNetworking.broadcast(server, payload);
    }
}
