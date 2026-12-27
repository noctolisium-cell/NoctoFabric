package com.noctolisium.noctofabric.core.foundation;

import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Собственная базовая шина жизненного цикла и тиков ядра NoctoFabric.
 * Заменяет зависимость от Fabric Lifecycle / Tick / Connection API прямыми миксинами ядра
 * с изоляцией исключений и предсказуемым порядком выполнения.
 */
public final class NoctoLifecycle {
    private static final List<Consumer<MinecraftServer>> SERVER_TICK_START = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> SERVER_TICK_END = new CopyOnWriteArrayList<>();
    private static final List<Consumer<MinecraftServer>> SERVER_STOPPING = new CopyOnWriteArrayList<>();
    private static final List<Consumer<ServerLevel>> LEVEL_TICK_START = new CopyOnWriteArrayList<>();
    private static final List<Consumer<ServerLevel>> LEVEL_TICK_END = new CopyOnWriteArrayList<>();
    private static final List<Consumer<ServerPlayer>> PLAYER_JOIN = new CopyOnWriteArrayList<>();
    private static final List<Consumer<ServerPlayer>> PLAYER_DISCONNECT = new CopyOnWriteArrayList<>();

    private NoctoLifecycle() {}

    public static void onServerTickStart(Consumer<MinecraftServer> listener) {
        if (listener != null) SERVER_TICK_START.add(listener);
    }

    public static void onServerTickEnd(Consumer<MinecraftServer> listener) {
        if (listener != null) SERVER_TICK_END.add(listener);
    }

    public static void onServerStopping(Consumer<MinecraftServer> listener) {
        if (listener != null) SERVER_STOPPING.add(listener);
    }

    public static void onLevelTickStart(Consumer<ServerLevel> listener) {
        if (listener != null) LEVEL_TICK_START.add(listener);
    }

    public static void onLevelTickEnd(Consumer<ServerLevel> listener) {
        if (listener != null) LEVEL_TICK_END.add(listener);
    }

    public static void onPlayerJoin(Consumer<ServerPlayer> listener) {
        if (listener != null) PLAYER_JOIN.add(listener);
    }

    public static void onPlayerDisconnect(Consumer<ServerPlayer> listener) {
        if (listener != null) PLAYER_DISCONNECT.add(listener);
    }

    public static void fireServerTickStart(MinecraftServer server) {
        dispatch(SERVER_TICK_START, server, "ServerTickStart");
    }

    public static void fireServerTickEnd(MinecraftServer server) {
        dispatch(SERVER_TICK_END, server, "ServerTickEnd");
    }

    public static void fireServerStopping(MinecraftServer server) {
        dispatch(SERVER_STOPPING, server, "ServerStopping");
    }

    public static void fireLevelTickStart(ServerLevel level) {
        dispatch(LEVEL_TICK_START, level, "LevelTickStart");
    }

    public static void fireLevelTickEnd(ServerLevel level) {
        dispatch(LEVEL_TICK_END, level, "LevelTickEnd");
    }

    public static void firePlayerJoin(ServerPlayer player) {
        dispatch(PLAYER_JOIN, player, "PlayerJoin");
    }

    public static void firePlayerDisconnect(ServerPlayer player) {
        dispatch(PLAYER_DISCONNECT, player, "PlayerDisconnect");
    }

    private static <T> void dispatch(List<Consumer<T>> listeners, T arg, String phase) {
        for (Consumer<T> listener : listeners) {
            try {
                listener.accept(arg);
            } catch (Throwable t) {
                NoctoFabricCore.LOGGER.error("[NoctoLifecycle] Ошибка в обработчике {}: {}", phase, t.getMessage(), t);
            }
        }
    }
}
