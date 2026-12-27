package com.noctolisium.noctofabric.core.world;

import com.noctolisium.noctofabric.api.event.InstanceEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.world.InstanceConfig;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.mixin.MinecraftServerAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.DerivedLevelData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Ядровый менеджер временных инстанс-измерений (рейды, данжи, арены боссов).
 * - Создаёт изолированный ServerLevel в рантайме без перезапуска сервера;
 * - Прогревает точку входа через «горячий якорь» NoctoFastTeleport для мгновенного входа;
 * - Автоматически эвакуирует игроков, закрывает мир, освобождает RAM и удаляет временные файлы диска.
 */
public final class NoctoInstanceManager {
    private static final Map<String, ActiveInstance> INSTANCES = new ConcurrentHashMap<>();
    private static final Map<UUID, ReturnPoint> RETURN_POINTS = new ConcurrentHashMap<>();

    public record InstanceHandle(
            String instanceId,
            ResourceKey<Level> dimensionKey,
            ServerLevel level,
            InstanceConfig config
    ) {}

    private record ReturnPoint(
            ResourceKey<Level> dimension,
            double x,
            double y,
            double z,
            float yRot,
            float xRot
    ) {}

    private static final class ActiveInstance {
        final InstanceHandle handle;
        final long createdAtMs;
        int emptyTicks = 0;

        ActiveInstance(InstanceHandle handle) {
            this.handle = handle;
            this.createdAtMs = System.currentTimeMillis();
        }
    }

    private NoctoInstanceManager() {}

    /**
     * Создаёт новое изолированное инстанс-измерение в рантайме и прогревает его точку входа в RAM.
     */
    public static InstanceHandle createInstance(MinecraftServer server, InstanceConfig config) {
        if (server == null || config == null) {
            throw new IllegalArgumentException("server и config не могут быть null");
        }

        String safePrefix = sanitizeId(config.instancePrefix());
        String shortUid = UUID.randomUUID().toString().substring(0, 8);
        String instanceId = safePrefix + "_" + shortUid;
        Identifier dimIdent = Identifier.fromNamespaceAndPath(NoctoFabricCore.CORE_ID, "inst_" + instanceId);
        ResourceKey<Level> dimensionKey = ResourceKey.create(Registries.DIMENSION, dimIdent);

        LevelStem templateStem = resolveTemplateStem(server, config.templateDimensionId());
        MinecraftServerAccessor accessor = (MinecraftServerAccessor) server;

        DerivedLevelData derivedData = new DerivedLevelData(
                server.getWorldData(),
                server.getWorldData().overworldData()
        );
        NoctoInstanceLevel instanceLevel = new NoctoInstanceLevel(
                server,
                accessor.nocto$getExecutor(),
                accessor.nocto$getStorageSource(),
                derivedData,
                dimensionKey,
                templateStem,
                List.of(),
                config.tickTime(),
                config.ephemeralNoDiskSave()
        );

        accessor.nocto$getLevels().put(dimensionKey, instanceLevel);

        BlockPos spawnPos = BlockPos.containing(config.spawnX(), config.spawnY(), config.spawnZ());
        NoctoFastTeleport.keepAnchorWarm("inst:" + instanceId, instanceLevel, spawnPos, 2);

        InstanceHandle handle = new InstanceHandle(instanceId, dimensionKey, instanceLevel, config);
        INSTANCES.put(instanceId, new ActiveInstance(handle));

        NoctoEventBus.CORE.post(new InstanceEvents.InstanceCreatedEvent(instanceId, dimIdent.toString()));
        NoctoFabricCore.LOGGER.info("Создан временный инстанс '{}' (измерение {}, ephemeral={})",
                instanceId, dimIdent, config.ephemeralNoDiskSave());
        return handle;
    }

    /**
     * Мгновенно переносит игрока внутрь инстанса через NoctoFastTeleport, сохраняя точку возврата.
     */
    public static CompletableFuture<Boolean> enterInstance(ServerPlayer player, String instanceId) {
        ActiveInstance active = instanceId == null ? null : INSTANCES.get(instanceId);
        if (player == null || active == null) {
            return CompletableFuture.completedFuture(false);
        }

        // Сохраняем точку возврата, только если игрок ещё не находится внутри другого инстанса
        if (!isInstanceDimension(player.level().dimension())) {
            RETURN_POINTS.put(player.getUUID(), new ReturnPoint(
                    player.level().dimension(),
                    player.getX(),
                    player.getY(),
                    player.getZ(),
                    player.getYRot(),
                    player.getXRot()
            ));
        }

        active.emptyTicks = 0;
        InstanceConfig cfg = active.handle.config();
        return NoctoFastTeleport.teleport(
                player,
                active.handle.level(),
                cfg.spawnX(),
                cfg.spawnY(),
                cfg.spawnZ(),
                player.getYRot(),
                player.getXRot(),
                2
        );
    }

    /**
     * Мгновенно возвращает игрока из инстанса на сохранённую точку возврата (или на спавн Overworld).
     */
    public static CompletableFuture<Boolean> leaveInstance(ServerPlayer player) {
        if (player == null) {
            return CompletableFuture.completedFuture(false);
        }
        MinecraftServer server = player.level().getServer();
        ReturnPoint ret = RETURN_POINTS.remove(player.getUUID());
        if (ret != null) {
            ServerLevel target = server.getLevel(ret.dimension());
            if (target != null) {
                return NoctoFastTeleport.teleport(player, target, ret.x(), ret.y(), ret.z(), ret.yRot(), ret.xRot(), 2);
            }
        }
        ServerLevel overworld = server.overworld();
        BlockPos spawn = overworld.getRespawnData().pos();
        return NoctoFastTeleport.teleport(player, overworld, spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5, 0.0f, 0.0f, 2);
    }

    /**
     * Закрывает инстанс: эвакуирует оставшихся игроков, снимает якорь, выгружает чанки и удаляет временные файлы.
     */
    public static boolean destroyInstance(MinecraftServer server, String instanceId, String reason) {
        ActiveInstance active = instanceId == null ? null : INSTANCES.remove(instanceId);
        if (active == null || server == null) {
            return false;
        }

        InstanceHandle handle = active.handle;
        String dimId = handle.dimensionKey().identifier().toString();
        NoctoEventBus.CORE.post(new InstanceEvents.InstanceClosingEvent(instanceId, dimId, reason));

        // 1. Эвакуируем всех игроков из закрываемого инстанса
        List<ServerPlayer> trapped = new ArrayList<>(handle.level().players());
        for (ServerPlayer player : trapped) {
            leaveInstance(player);
        }

        // 2. Снимаем горячий якорь и удаляем измерение из карты уровней сервера
        NoctoFastTeleport.releaseAnchor(server, "inst:" + instanceId);
        MinecraftServerAccessor accessor = (MinecraftServerAccessor) server;
        accessor.nocto$getLevels().remove(handle.dimensionKey());

        // 3. Закрываем ServerLevel (освобождение чанк-кэша и RAM)
        try {
            handle.level().close();
        } catch (IOException e) {
            NoctoFabricCore.LOGGER.warn("Ошибка закрытия инстанса '{}': {}", instanceId, e.getMessage());
        }

        // 4. Асинхронно удаляем временную папку измерения с диска
        if (handle.config().ephemeralNoDiskSave()) {
            Path dimPath = accessor.nocto$getStorageSource().getDimensionPath(handle.dimensionKey());
            CompletableFuture.runAsync(() -> deleteDirectoryQuietly(dimPath));
        }

        NoctoEventBus.CORE.post(new InstanceEvents.InstanceClosedEvent(instanceId, dimId));
        NoctoFabricCore.LOGGER.info("Инстанс '{}' закрыт и выгружен из RAM (причина: {})", instanceId, reason);
        return true;
    }

    /**
     * Вызывается в ServerTickEvents.END_SERVER_TICK: авто-удаляет пустые и просроченные инстансы.
     */
    public static void tickServer(MinecraftServer server) {
        if (INSTANCES.isEmpty()) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        List<String> toCloseIdle = null;
        List<String> toCloseExpired = null;

        for (ActiveInstance inst : INSTANCES.values()) {
            InstanceConfig cfg = inst.handle.config();
            if (cfg.maxLifetimeSeconds() > 0 && (nowMs - inst.createdAtMs) >= cfg.maxLifetimeSeconds() * 1000L) {
                if (toCloseExpired == null) toCloseExpired = new ArrayList<>();
                toCloseExpired.add(inst.handle.instanceId());
                continue;
            }
            if (inst.handle.level().players().isEmpty()) {
                inst.emptyTicks++;
                if (cfg.idleAutoCloseSeconds() > 0 && inst.emptyTicks >= cfg.idleAutoCloseSeconds() * 20) {
                    if (toCloseIdle == null) toCloseIdle = new ArrayList<>();
                    toCloseIdle.add(inst.handle.instanceId());
                }
            } else {
                inst.emptyTicks = 0;
            }
        }

        if (toCloseExpired != null) {
            for (String id : toCloseExpired) {
                destroyInstance(server, id, "lifetime_expired");
            }
        }
        if (toCloseIdle != null) {
            for (String id : toCloseIdle) {
                destroyInstance(server, id, "idle_empty");
            }
        }
    }

    public static void shutdownAll(MinecraftServer server) {
        for (String id : new ArrayList<>(INSTANCES.keySet())) {
            destroyInstance(server, id, "server_stopping");
        }
        RETURN_POINTS.clear();
    }

    public static InstanceHandle getInstance(String instanceId) {
        ActiveInstance active = instanceId == null ? null : INSTANCES.get(instanceId);
        return active != null ? active.handle : null;
    }

    public static int activeInstanceCount() {
        return INSTANCES.size();
    }

    public static boolean isInstanceDimension(ResourceKey<Level> key) {
        return key != null
                && NoctoFabricCore.CORE_ID.equals(key.identifier().getNamespace())
                && key.identifier().getPath().startsWith("inst_");
    }

    private static LevelStem resolveTemplateStem(MinecraftServer server, String templateDimensionId) {
        Registry<LevelStem> stems = server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM);
        if (templateDimensionId != null && !templateDimensionId.isBlank()) {
            Identifier id = Identifier.tryParse(templateDimensionId);
            if (id != null) {
                LevelStem found = stems.getValue(ResourceKey.create(Registries.LEVEL_STEM, id));
                if (found != null) {
                    return found;
                }
            }
        }
        LevelStem overworld = stems.getValue(LevelStem.OVERWORLD);
        if (overworld == null) {
            throw new IllegalStateException("Базовый LevelStem.OVERWORLD не найден в реестре измерений");
        }
        return overworld;
    }

    private static String sanitizeId(String raw) {
        if (raw == null || raw.isBlank()) {
            return "arena";
        }
        String lower = raw.toLowerCase().replaceAll("[^a-z0-9_]", "_");
        return lower.length() > 24 ? lower.substring(0, 24) : lower;
    }

    private static void deleteDirectoryQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
