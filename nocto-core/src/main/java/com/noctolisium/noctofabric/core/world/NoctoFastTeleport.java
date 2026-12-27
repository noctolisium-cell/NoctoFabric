package com.noctolisium.noctofabric.core.world;

import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.TeleportEvents;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.network.NoctoNetSync;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Ядровый движок практически мгновенного телепорта между измерениями (Minecraft 26.4.1).
 * Убирает 3 главных тормоза ванили:
 * 1. Асинхронный прогрев целевых чанков через ServerChunkCache#addTicketAndLoadWithRadius ДО самого переноса игрока
 *    (без фриза главного тика сервера и без проваливания в пустоту).
 * 2. Поддержка «горячих якорей» (хабы, арены боссов, точки данжей) — чанки уже в памяти, телепорт за 1 тик (~0 мс).
 * 3. Сигнал FastTeleportHintS2C на клиент, отключающий искусственную задержку ванильного LevelLoadingScreen.
 */
public final class NoctoFastTeleport {
    private static final int DEFAULT_PRELOAD_RADIUS = 2; // 5x5 чанков вокруг точки прилёта
    private static final long MAX_PRELOAD_WAIT_MS = 2500L;

    private static final Set<UUID> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<String, WarmAnchor> WARM_ANCHORS = new ConcurrentHashMap<>();

    private record WarmAnchor(ResourceKey<Level> dimension, ChunkPos chunkPos, int radius) {}

    private NoctoFastTeleport() {}

    /**
     * Прогревает целевую область заранее (например, когда игрок подходит к порталу или нажимает кнопку телепорта).
     */
    public static CompletableFuture<?> preloadZone(ServerLevel targetLevel, double x, double z, int radius) {
        if (targetLevel == null) {
            return CompletableFuture.completedFuture(null);
        }
        ChunkPos chunkPos = new ChunkPos(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4);
        int safeRadius = Math.clamp(radius, 1, 5);
        return targetLevel.getChunkSource().addTicketAndLoadWithRadius(TicketType.PORTAL, chunkPos, safeRadius);
    }

    /**
     * Регистрирует «горячий якорь» (хаб, арена босса, вход в данж): держит чанки прогретыми в RAM
     * для гарантированного телепорта за 1 тик без ожидания диска.
     */
    public static void keepAnchorWarm(String anchorId, ServerLevel level, BlockPos pos, int radius) {
        if (anchorId == null || level == null || pos == null) {
            return;
        }
        ChunkPos chunkPos = new ChunkPos(pos.getX() >> 4, pos.getZ() >> 4);
        int safeRadius = Math.clamp(radius, 1, 4);
        level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, chunkPos, safeRadius);
        WARM_ANCHORS.put(anchorId, new WarmAnchor(level.dimension(), chunkPos, safeRadius));
    }

    public static void releaseAnchor(MinecraftServer server, String anchorId) {
        WarmAnchor removed = anchorId == null ? null : WARM_ANCHORS.remove(anchorId);
        if (removed != null && server != null) {
            ServerLevel level = server.getLevel(removed.dimension());
            if (level != null) {
                level.getChunkSource().removeTicketWithRadius(TicketType.PORTAL, removed.chunkPos(), removed.radius());
            }
        }
    }

    /**
     * Мгновенный телепорт игрока в указанное измерение по ResourceKey (1-строчный вызов для контент-модов).
     */
    public static CompletableFuture<Boolean> teleport(
            ServerPlayer player,
            ResourceKey<Level> targetDimension,
            double x,
            double y,
            double z
    ) {
        if (player == null || targetDimension == null) {
            return CompletableFuture.completedFuture(false);
        }
        ServerLevel targetLevel = player.level().getServer().getLevel(targetDimension);
        if (targetLevel == null) {
            return CompletableFuture.completedFuture(false);
        }
        return teleport(player, targetLevel, x, y, z, player.getYRot(), player.getXRot(), DEFAULT_PRELOAD_RADIUS);
    }

    /**
     * Мгновенный межпространственный телепорт с асинхронным прогревом чанков и обходом экрана загрузки.
     */
    public static CompletableFuture<Boolean> teleport(
            ServerPlayer player,
            ServerLevel targetLevel,
            double x,
            double y,
            double z,
            float yRot,
            float xRot,
            int preloadRadius
    ) {
        if (player == null || targetLevel == null || player.hasDisconnected()) {
            return CompletableFuture.completedFuture(false);
        }

        UUID uuid = player.getUUID();
        if (!IN_FLIGHT.add(uuid)) {
            return CompletableFuture.completedFuture(false);
        }

        String fromDimId = player.level().dimension().identifier().toString();
        String toDimId = targetLevel.dimension().identifier().toString();

        TeleportEvents.PreCrossDimensionTeleportEvent preEvent = NoctoEventBus.CORE.post(
                new TeleportEvents.PreCrossDimensionTeleportEvent(uuid, fromDimId, toDimId, x, y, z)
        );
        if (preEvent.isCancelled()) {
            IN_FLIGHT.remove(uuid);
            return CompletableFuture.completedFuture(false);
        }

        long startNs = System.nanoTime();
        MinecraftServer server = targetLevel.getServer();
        ChunkPos targetChunk = new ChunkPos(((int) Math.floor(x)) >> 4, ((int) Math.floor(z)) >> 4);

        // Быстрый путь: целевой чанк уже загружен в памяти (или телепорт в горячий якорь / то же измерение)
        if (targetLevel.hasChunk(targetChunk.x(), targetChunk.z())) {
            targetLevel.getChunkSource().addTicketWithRadius(TicketType.PORTAL, targetChunk, Math.clamp(preloadRadius, 1, 4));
            boolean ok = executeTransitionNow(player, targetLevel, x, y, z, yRot, xRot, fromDimId, toDimId, startNs);
            IN_FLIGHT.remove(uuid);
            return CompletableFuture.completedFuture(ok);
        }

        // Асинхронный прогрев холодных чанков без фриза главного потока сервера
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        preloadZone(targetLevel, x, z, preloadRadius)
                .orTimeout(MAX_PRELOAD_WAIT_MS, TimeUnit.MILLISECONDS)
                .whenComplete((_, err) -> server.execute(() -> {
                    try {
                        if (err != null) {
                            NoctoFabricCore.LOGGER.warn("NoctoFastTeleport preload fallback for {}: {}", player.getScoreboardName(), err.getMessage());
                        }
                        if (player.hasDisconnected()) {
                            result.complete(false);
                            return;
                        }
                        boolean ok = executeTransitionNow(player, targetLevel, x, y, z, yRot, xRot, fromDimId, toDimId, startNs);
                        result.complete(ok);
                    } finally {
                        IN_FLIGHT.remove(uuid);
                    }
                }));
        return result;
    }

    private static boolean executeTransitionNow(
            ServerPlayer player,
            ServerLevel targetLevel,
            double x,
            double y,
            double z,
            float yRot,
            float xRot,
            String fromDimId,
            String toDimId,
            long startNs
    ) {
        boolean crossDim = player.level() != targetLevel;
        if (crossDim) {
            // Сообщаем клиенту ДО отправки Respawn-пакета, чтобы он пропустил задержку LevelLoadingScreen
            NoctoNetSync.sendFastTeleportHint(player, 1500);
        }

        TeleportTransition transition = new TeleportTransition(
                targetLevel,
                new Vec3(x, y, z),
                Vec3.ZERO,
                yRot,
                xRot,
                TeleportTransition.DO_NOTHING
        );
        NoctoMovementGuard.grantGrace(
                player.getUUID(),
                com.noctolisium.noctofabric.api.config.NoctoMovementConfig.teleportGraceTicks()
        );
        ServerPlayer moved = player.teleport(transition);
        if (moved == null) {
            return false;
        }

        if (crossDim) {
            NoctoNetSync.syncPlayerStats(moved, true);
        }

        long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs);
        NoctoEventBus.CORE.post(new TeleportEvents.PostCrossDimensionTeleportEvent(
                moved.getUUID(), fromDimId, toDimId, x, y, z, elapsedMs
        ));
        return true;
    }

    public static void clearAll() {
        IN_FLIGHT.clear();
        WARM_ANCHORS.clear();
    }
}
