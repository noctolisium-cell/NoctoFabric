package com.noctolisium.noctofabric.core;

import com.noctolisium.noctofabric.api.config.NoctoCoreConfig;
import com.noctolisium.noctofabric.api.skill.SkillNode;
import com.noctolisium.noctofabric.api.skill.SkillTreeDefinition;
import com.noctolisium.noctofabric.api.skill.StatModifier;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;
import com.noctolisium.noctofabric.core.command.NoctoCommands;
import com.noctolisium.noctofabric.core.config.NoctoConfigLoader;
import com.noctolisium.noctofabric.core.config.NoctoConfigLoader.LoadedConfig;
import com.noctolisium.noctofabric.core.gacha.NoctoGachaManager;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.core.skill.SkillTreeManager;
import com.noctolisium.noctofabric.core.storage.PostgresStorageProvider;
import com.noctolisium.noctofabric.core.storage.SqliteStorageProvider;
import com.noctolisium.noctofabricapi.lifecycle.NoctoServerLifecycleEvents;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Главная точка входа ядра NoctoFabric (Minecraft 26.4.1 / Fabric 0.20.1 / Java 25).
 */
public final class NoctoFabricCore implements ModInitializer {
    public static final String CORE_ID = "noctofabric";
    public static final Logger LOGGER = LoggerFactory.getLogger("NoctoFabric");

    private static LoadedConfig loadedConfig;
    private static NoctoStorageProvider storageProvider;
    private static SkillTreeManager skillTreeManager;
    private static NoctoGachaManager gachaManager;

    @Override
    public void onInitialize() {
        Path configDir = FabricLoader.getInstance().getConfigDir();
        loadedConfig = NoctoConfigLoader.loadOrCreate(configDir.resolve("noctofabric.toml"));
        NoctoCoreConfig coreCfg = loadedConfig.core();

        com.noctolisium.noctofabric.api.config.NoctoCombatConfig.setDefenseMode(coreCfg.defenseMode());
        com.noctolisium.noctofabric.core.item.NoctoDataComponents.register();
        com.noctolisium.noctofabric.core.world.NoctoZoneEngine.init();
        com.noctolisium.noctofabric.core.state.NoctoStateEngine.init();
        com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry.init();

        boolean nativeOk = false;
        if (coreCfg.enableRustNative()) {
            nativeOk = NoctoNativeBridge.isLoaded() || NoctoNativeBridge.init();
        }

        storageProvider = initStorage(configDir, loadedConfig);
        com.noctolisium.noctofabric.core.party.NoctoPartyEngine.bindStorage(storageProvider);
        skillTreeManager = new SkillTreeManager(storageProvider);
        registerDefaultDemoTree();

        gachaManager = new NoctoGachaManager(storageProvider);
        int bannerCount = 0;
        if (coreCfg.enableGachaEngine()) {
            bannerCount = gachaManager.loadBannersFromDirectory(configDir.resolve("noctofabric").resolve("banners"));
        }

        NoctoCommands.register();
        com.noctolisium.noctofabric.core.network.NoctoNetSync.registerCommon();
        com.noctolisium.noctofabric.core.party.NoctoPartyNet.registerCommon();
        com.noctolisium.noctofabric.core.state.NoctoStateNet.registerCommon();
        com.noctolisium.noctofabric.core.combat.NoctoCombatFeelNet.registerCommon();

        final java.util.Map<net.minecraft.resources.ResourceKey<net.minecraft.world.level.Level>, Long> dimTickStarts =
                new java.util.concurrent.ConcurrentHashMap<>();

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onServerTickStart(server ->
                com.noctolisium.noctofabric.core.profiler.NoctoProfiler.onServerTickStart()
        );

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onLevelTickStart(level ->
                dimTickStarts.put(level.dimension(), System.nanoTime())
        );

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onLevelTickEnd(level -> {
            com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.tickLevelPlayers(level);
            com.noctolisium.noctofabric.core.world.NoctoZoneEngine.tickLevel(level);
            com.noctolisium.noctofabric.core.party.NoctoPartyEngine.tickLevel(level);
            com.noctolisium.noctofabric.core.combat.NoctoReactionEngine.tickLevel(level);
            com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.tickLevel(level);
            com.noctolisium.noctofabric.core.machine.NoctoNetworkGraph.tickDimension(level.dimension().identifier().toString());
            com.noctolisium.noctofabric.core.machine.NoctoMachineEngine.tickLevel(level);
            Long start = dimTickStarts.remove(level.dimension());
            if (start != null) {
                com.noctolisium.noctofabric.core.profiler.NoctoProfiler.recordDimensionTick(level, System.nanoTime() - start);
            }
        });

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onServerTickEnd(server -> {
            com.noctolisium.noctofabric.core.foundation.NoctoScheduler.tickServer(server);
            com.noctolisium.noctofabric.core.world.NoctoStructureStreamer.tickServer();
            com.noctolisium.noctofabric.core.world.NoctoInstanceManager.tickServer(server);
            com.noctolisium.noctofabric.core.profiler.NoctoProfiler.onServerTickEnd();
        });

        com.noctolisium.noctofabric.core.threading.NoctoParallelEngine.init();

        // Обходная точка для локальной игры (IntegratedServer): при каждом входе в локальный мир
        // поднимаем изолированный SQLite в <world>/data/noctofabric.db и перезапускаем CPU-пул.
        NoctoServerLifecycleEvents.SERVER_STARTING.register(server -> {
            com.noctolisium.noctofabric.core.threading.NoctoParallelEngine.init();
            if (!server.isDedicatedServer()) {
                Path worldDb = server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                        .resolve("data")
                        .resolve("noctofabric.db");
                rebindActiveStorage(initLocalWorldSqlite(worldDb));
                LOGGER.info("NoctoFabric Local World Bypass: используется изолированная БД мира {}", worldDb);
            } else if (storageProvider == null) {
                rebindActiveStorage(initStorage(configDir, loadedConfig));
            }
        });

        NoctoServerLifecycleEvents.SERVER_STARTED.register(server -> {
            com.noctolisium.noctofabric.core.network.NoctoNetSync.bindServer(server);
            com.noctolisium.noctofabric.core.world.NoctoZoneEngine.loadFromWorld(server);
            com.noctolisium.noctofabric.core.world.NoctoInstancedLootEngine.bindAndLoadWorld(server);
            com.noctolisium.noctofabric.core.state.NoctoStateEngine.bindAndLoadWorld(server, configDir);
            com.noctolisium.noctofabric.core.data.NoctoDataPackLoader.reloadAll(server.getResourceManager());
            com.noctolisium.noctofabric.core.profiler.NoctoMemoryOptimizer.runPostBootstrapPass();
        });

        NoctoServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (success) {
                com.noctolisium.noctofabric.core.data.NoctoDataPackLoader.reloadAll(resourceManager);
            }
        });

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onPlayerJoin(player -> {
            com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.syncEntityEquipment(player, true);
            com.noctolisium.noctofabric.core.party.NoctoPartyEngine.loadAndSyncOnJoin(player);
        });

        NoctoServerLifecycleEvents.ENTITY_UNLOAD.register((entity, world) -> {
            if (!(entity instanceof net.minecraft.server.level.ServerPlayer)) {
                java.util.UUID id = entity.getUUID();
                com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.evict(id);
                com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.clearEntity(id);
                com.noctolisium.noctofabric.core.combat.NoctoReactionEngine.clearEntity(id);
                com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry.evict(id);
                com.noctolisium.noctofabric.core.state.NoctoStateEngine.clearOwner(com.noctolisium.noctofabric.api.state.StateScope.ENTITY, id.toString());
                com.noctolisium.noctofabric.core.foundation.NoctoScheduler.cancelByOwner(id);
                com.noctolisium.noctofabric.core.foundation.NoctoCooldowns.clearOwner(id);
            }
        });

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onPlayerDisconnect(player -> {
            java.util.UUID id = player.getUUID();
            com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.evict(id);
            com.noctolisium.noctofabric.core.world.NoctoMovementGuard.evict(id);
            com.noctolisium.noctofabric.core.world.NoctoZoneEngine.evictPlayer(id);
            com.noctolisium.noctofabric.core.party.NoctoPartyEngine.saveAndEvictPlayer(player);
            com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.clearEntity(id);
            com.noctolisium.noctofabric.core.combat.NoctoReactionEngine.clearEntity(id);
            com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry.evict(id);
            com.noctolisium.noctofabric.core.foundation.NoctoScheduler.cancelByOwner(id);
            com.noctolisium.noctofabric.core.foundation.NoctoCooldowns.clearOwner(id);
        });

        com.noctolisium.noctofabric.core.foundation.NoctoLifecycle.onServerStopping(server -> {
            com.noctolisium.noctofabric.core.state.NoctoStateEngine.saveNow();
            com.noctolisium.noctofabric.core.world.NoctoInstancedLootEngine.saveNow();
            com.noctolisium.noctofabric.core.world.NoctoInstancedLootEngine.clearAll();
            com.noctolisium.noctofabric.core.machine.NoctoMachineEngine.clearAll();
            com.noctolisium.noctofabric.core.machine.NoctoNetworkGraph.clearAll();
            com.noctolisium.noctofabric.core.foundation.NoctoScheduler.clearAll();
            com.noctolisium.noctofabric.core.foundation.NoctoCooldowns.clearAll();
            com.noctolisium.noctofabric.core.world.NoctoStructureStreamer.cancelAll();
            com.noctolisium.noctofabric.core.weapon.NoctoWeaponRegistry.invalidateCache();
            com.noctolisium.noctofabric.core.world.NoctoInstanceManager.shutdownAll(server);
            com.noctolisium.noctofabric.core.world.NoctoCowOverlayManager.clearAll();
            com.noctolisium.noctofabric.core.world.NoctoFastTeleport.clearAll();
            com.noctolisium.noctofabric.core.world.NoctoMovementGuard.clearAll();
            com.noctolisium.noctofabric.core.world.NoctoZoneEngine.saveToBoundWorld();
            com.noctolisium.noctofabric.core.world.NoctoZoneEngine.clearAll();
            com.noctolisium.noctofabric.core.party.NoctoPartyEngine.saveAllAndClear();
            com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.clearAll();
            com.noctolisium.noctofabric.core.profiler.NoctoProfiler.clearAll();
            com.noctolisium.noctofabric.core.network.NoctoNetSync.clearServerCaches();
            com.noctolisium.noctofabric.core.threading.NoctoParallelEngine.shutdown();
            if (storageProvider != null) {
                storageProvider.shutdown();
                storageProvider = null;
            }
        });

        com.noctolisium.noctofabric.core.loader.NoctoModLoader.initializeCommonMods();

        LOGGER.info("NoctoFabric Core запущен | Minecraft 26.4.1 | Rust Native: {} | Storage: {} | Баннеров: {} | NoctoMods: {}",
                nativeOk ? "ACTIVE (FFM off-heap)" : "JAVA FALLBACK",
                storageProvider.providerId(),
                bannerCount,
                com.noctolisium.noctofabric.core.loader.NoctoModLoader.loadedMods().size());
    }

    /**
     * Регистрирует базовую демонстрационную ветку класса 'echo_blade' для мгновенного тестирования /nocto skill.
     */
    private static void registerDefaultDemoTree() {
        SkillTreeDefinition echoBlade = new SkillTreeDefinition(
                "echo_blade",
                "Клинок Эха",
                List.of(
                        new SkillNode(
                                "echo_root",
                                "echo_blade",
                                "Пробуждение Скалька",
                                SkillNode.NodeKind.PASSIVE_STAT,
                                5,
                                1,
                                List.of(),
                                List.of(),
                                List.of(
                                        new StatModifier("atk", StatModifier.Operation.FLAT, 4.0),
                                        new StatModifier("crit_chance", StatModifier.Operation.FLAT, 0.02)
                                )
                        ),
                        new SkillNode(
                                "branch_reaper",
                                "echo_blade",
                                "Путь Жнеца (крит-ветка)",
                                SkillNode.NodeKind.SKILL_MODIFIER,
                                3,
                                2,
                                List.of("echo_root"),
                                List.of("branch_warden"),
                                List.of(
                                        new StatModifier("crit_multiplier", StatModifier.Operation.FLAT, 0.15),
                                        new StatModifier("armor_pen_pct", StatModifier.Operation.FLAT, 0.05)
                                )
                        ),
                        new SkillNode(
                                "branch_warden",
                                "echo_blade",
                                "Путь Хранителя (щит-ветка)",
                                SkillNode.NodeKind.SKILL_MODIFIER,
                                3,
                                2,
                                List.of("echo_root"),
                                List.of("branch_reaper"),
                                List.of(
                                        new StatModifier("defense", StatModifier.Operation.FLAT, 20.0),
                                        new StatModifier("max_hp", StatModifier.Operation.PERCENT_ADD, 0.08)
                                )
                        ),
                        new SkillNode(
                                "echo_ult",
                                "echo_blade",
                                "Резонанс Бездны (Ульта)",
                                SkillNode.NodeKind.ULTIMATE,
                                1,
                                3,
                                List.of("echo_root"),
                                List.of(),
                                List.of(
                                        new StatModifier("aether_damage_pct", StatModifier.Operation.PERCENT_ADD, 0.25)
                                )
                        )
                ),
                Map.of(
                        "atk", 10.0,
                        "defense", 15.0,
                        "crit_chance", 0.05,
                        "crit_multiplier", 1.5,
                        "max_hp", 20.0
                )
        );
        skillTreeManager.registerTree(echoBlade);
    }

    private static NoctoStorageProvider initStorage(Path configDir, LoadedConfig cfg) {
        String backend = cfg.core().storageBackend();
        if ("postgresql".equalsIgnoreCase(backend) || "postgres".equalsIgnoreCase(backend)) {
            try {
                PostgresStorageProvider pg = new PostgresStorageProvider(cfg.postgres());
                pg.initialize();
                return pg;
            } catch (Exception e) {
                if (!cfg.fallbackToSqliteOnError()) {
                    throw new RuntimeException("Не удалось подключиться к PostgreSQL (fallback отключён)", e);
                }
                LOGGER.error("PostgreSQL недоступен ({}). Откат на встроенный SQLite.", e.getMessage());
            }
        }

        Path dbPath = configDir.resolve("noctofabric").resolve(cfg.sqliteFileName());
        SqliteStorageProvider sqlite = new SqliteStorageProvider(dbPath);
        sqlite.initialize();
        return sqlite;
    }

    private static NoctoStorageProvider initLocalWorldSqlite(Path worldDbPath) {
        SqliteStorageProvider sqlite = new SqliteStorageProvider(worldDbPath);
        sqlite.initialize();
        return sqlite;
    }

    private static void rebindActiveStorage(NoctoStorageProvider next) {
        NoctoStorageProvider prev = storageProvider;
        if (prev != null && prev != next) {
            try {
                prev.shutdown();
            } catch (Exception ignored) {
            }
        }
        storageProvider = next;
        com.noctolisium.noctofabric.core.party.NoctoPartyEngine.bindStorage(next);
        if (skillTreeManager != null) {
            skillTreeManager.rebindStorage(next);
        }
        if (gachaManager != null) {
            gachaManager.rebindStorage(next);
        }
    }

    public static NoctoCoreConfig getConfig() {
        return loadedConfig.core();
    }

    public static NoctoStorageProvider getStorage() {
        return storageProvider;
    }

    public static SkillTreeManager getSkillTreeManager() {
        return skillTreeManager;
    }

    public static NoctoGachaManager getGachaManager() {
        return gachaManager;
    }
}
