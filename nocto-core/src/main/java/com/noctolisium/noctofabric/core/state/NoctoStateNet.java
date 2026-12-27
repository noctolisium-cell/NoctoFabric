package com.noctolisium.noctofabric.core.state;

import com.noctolisium.noctofabric.api.state.StateScope;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.foundation.NoctoLifecycle;
import com.noctolisium.noctofabric.core.foundation.NoctoNetChannel;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Дельта-синхронизация состояний NoctoStateEngine и тегов окружения на клиент
 * поверх собственного сетевого фасада NoctoNetChannel и NoctoLifecycle.
 */
public final class NoctoStateNet {
    private static volatile boolean registered = false;

    private NoctoStateNet() {}

    public record StateSyncS2C(
            byte scopeOrd,
            String ownerId,
            String key,
            boolean cleared,
            String value
    ) implements CustomPacketPayload {
        public static final Type<StateSyncS2C> TYPE =
                new Type<>(Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "state_sync"));

        public static final StreamCodec<RegistryFriendlyByteBuf, StateSyncS2C> CODEC =
                StreamCodec.of(
                        (buf, p) -> {
                            buf.writeByte(p.scopeOrd());
                            buf.writeUtf(p.ownerId() == null ? "" : p.ownerId(), 128);
                            buf.writeUtf(p.key() == null ? "" : p.key(), 128);
                            buf.writeBoolean(p.cleared());
                            buf.writeUtf(p.value() == null ? "" : p.value(), 512);
                        },
                        buf -> new StateSyncS2C(
                                buf.readByte(),
                                buf.readUtf(128),
                                buf.readUtf(128),
                                buf.readBoolean(),
                                buf.readUtf(512)
                        )
                );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        public StateScope scope() {
            StateScope[] values = StateScope.values();
            int idx = scopeOrd & 0xFF;
            return idx < values.length ? values[idx] : StateScope.WORLD;
        }
    }

    public static synchronized void registerCommon() {
        if (registered) {
            return;
        }
        registered = true;
        NoctoNetChannel.registerS2C(StateSyncS2C.TYPE, StateSyncS2C.CODEC);
        NoctoLifecycle.onPlayerJoin(NoctoStateEngine::syncInitialToPlayer);
    }

    public static void sendToPlayer(ServerPlayer player, StateScope scope, String ownerId, String key, String value) {
        if (player == null) {
            return;
        }
        boolean cleared = value == null;
        NoctoNetChannel.sendToPlayer(player, new StateSyncS2C(
                (byte) scope.ordinal(),
                ownerId == null ? "" : ownerId,
                key,
                cleared,
                cleared ? "" : value
        ));
    }

    public static void broadcastToAll(MinecraftServer server, StateScope scope, String ownerId, String key, String value) {
        if (server == null) {
            return;
        }
        boolean cleared = value == null;
        NoctoNetChannel.broadcast(server, new StateSyncS2C(
                (byte) scope.ordinal(),
                ownerId == null ? "" : ownerId,
                key,
                cleared,
                cleared ? "" : value
        ));
    }
}
