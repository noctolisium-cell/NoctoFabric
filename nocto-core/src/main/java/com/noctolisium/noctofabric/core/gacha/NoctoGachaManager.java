package com.noctolisium.noctofabric.core.gacha;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.noctolisium.noctofabric.api.config.NoctoCoreConfig;
import com.noctolisium.noctofabric.api.event.GachaEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.gacha.GachaBanner;
import com.noctolisium.noctofabric.api.gacha.GachaRollResult;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider.GachaPityState;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge.NativeGachaRollResult;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Серверно-авторитетный движок гачи NoctoGachaManager:
 * - data-driven загрузка баннеров из config/noctofabric/banners/*.json;
 * - защита от гонок и дюпов (per-player блокировка на время серии круток);
 * - расчёт круток через Rust CSPRNG (NoctoNativeBridge.rollGacha);
 * - сохранение гаранта в NoctoStorageProvider и публикация событий в NoctoEventBus.CORE.
 */
public final class NoctoGachaManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private volatile NoctoStorageProvider storage;
    private final Map<String, GachaBanner> banners = new ConcurrentHashMap<>();
    private final Map<UUID, Object> playerLocks = new ConcurrentHashMap<>();

    public NoctoGachaManager(NoctoStorageProvider storage) {
        this.storage = storage;
    }

    /**
     * Перепривязывает хранилище при открытии нового локального мира (IntegratedServer).
     */
    public void rebindStorage(NoctoStorageProvider newStorage) {
        this.storage = newStorage;
        this.playerLocks.clear();
    }

    public void registerBanner(GachaBanner banner) {
        List<String> errors = banner.validate();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "Невалидный баннер '" + banner.bannerId() + "': " + String.join("; ", errors)
            );
        }
        banners.put(banner.bannerId(), banner);
    }

    public GachaBanner getBanner(String bannerId) {
        return banners.get(bannerId);
    }

    public Map<String, GachaBanner> getAllBanners() {
        return Collections.unmodifiableMap(banners);
    }

    /**
     * Загружает все JSON-описания баннеров из указанной папки.
     * Если папка пуста, создаёт один пример баннера (example_standard.json) для быстрого старта.
     */
    public int loadBannersFromDirectory(Path bannersDir) {
        try {
            Files.createDirectories(bannersDir);
            List<Path> jsonFiles;
            try (Stream<Path> stream = Files.list(bannersDir)) {
                jsonFiles = stream
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().endsWith(".json"))
                        .toList();
            }

            if (jsonFiles.isEmpty()) {
                GachaBanner sample = new GachaBanner(
                        "standard_echo",
                        "standard_pool",
                        "Эхо Звёзд (Стандартный баннер)",
                        0.006,
                        74,
                        90,
                        0L,
                        0L,
                        List.of("nocto:class_echo_blade"),
                        List.of("nocto:class_vanguard", "nocto:class_pyromancer", "nocto:class_cryo_warden"),
                        List.of("nocto:weapon_sculk_edge", "nocto:weapon_astral_staff", "nocto:weapon_frost_lance"),
                        List.of("nocto:relic_shard_common", "nocto:relic_crystal_common", "nocto:relic_core_common")
                );
                Path samplePath = bannersDir.resolve("standard_echo.json");
                Files.writeString(samplePath, GSON.toJson(sample), StandardCharsets.UTF_8);
                registerBanner(sample);
                return 1;
            }

            int loaded = 0;
            for (Path file : jsonFiles) {
                try {
                    String json = Files.readString(file, StandardCharsets.UTF_8);
                    GachaBanner banner = GSON.fromJson(json, GachaBanner.class);
                    if (banner != null) {
                        registerBanner(banner);
                        loaded++;
                    }
                } catch (Exception e) {
                    NoctoFabricCore.LOGGER.error("Ошибка загрузки баннера {}: {}", file.getFileName(), e.getMessage());
                }
            }
            return loaded;
        } catch (IOException e) {
            NoctoFabricCore.LOGGER.error("Не удалось прочитать папку баннеров {}: {}", bannersDir, e.getMessage());
            return 0;
        }
    }

    /**
     * Выполняет серию серверных круток (от 1 до 10) с сохранением гаранта и событиями.
     */
    public CompletableFuture<List<GachaRollResult>> roll(UUID playerUuid, String bannerId, int count) {
        NoctoCoreConfig cfg = NoctoFabricCore.getConfig();
        if (cfg != null && !cfg.enableGachaEngine()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Гача-движок отключён в config/noctofabric.toml"));
        }
        if (count < 1 || count > 10) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Допустимо от 1 до 10 круток за один запрос"));
        }

        GachaBanner banner = banners.get(bannerId);
        if (banner == null) {
            return CompletableFuture.failedFuture(new IllegalArgumentException("Баннер не найден: " + bannerId));
        }
        long now = System.currentTimeMillis();
        if (!banner.isActiveAt(now)) {
            return CompletableFuture.failedFuture(new IllegalStateException("Баннер '" + bannerId + "' сейчас не активен"));
        }

        GachaEvents.PreGachaRollEvent preEvent = NoctoEventBus.CORE.post(
                new GachaEvents.PreGachaRollEvent(playerUuid, bannerId, count)
        );
        if (preEvent.isCancelled()) {
            return CompletableFuture.failedFuture(new IllegalStateException(
                    preEvent.cancelReason().isEmpty() ? "Крутка отменена обработчиком PreGachaRollEvent" : preEvent.cancelReason()
            ));
        }

        return storage.loadGachaPity(playerUuid, banner.pityPoolId()).thenCompose(initialPity -> {
            Object lock = playerLocks.computeIfAbsent(playerUuid, _ -> new Object());
            List<GachaRollResult> results = new ArrayList<>(count);
            GachaPityState finalPity;

            synchronized (lock) {
                int pity5 = initialPity.pity5();
                int pity4 = initialPity.pity4();
                boolean guaranteed5 = initialPity.guaranteed5();

                for (int i = 0; i < count; i++) {
                    NativeGachaRollResult nativeRes = NoctoNativeBridge.rollGacha(
                            pity5,
                            pity4,
                            guaranteed5,
                            banner.baseRate5(),
                            banner.softPityStart(),
                            banner.hardPity()
                    );

                    String rewardId = pickReward(banner, nativeRes.rarity(), nativeRes.wonFeatured());
                    pity5 = nativeRes.newPity5();
                    pity4 = nativeRes.newPity4();
                    guaranteed5 = nativeRes.newGuaranteed5();

                    results.add(new GachaRollResult(
                            banner.bannerId(),
                            banner.pityPoolId(),
                            nativeRes.rarity(),
                            nativeRes.wonFeatured(),
                            rewardId,
                            pity5,
                            pity4,
                            guaranteed5,
                            System.currentTimeMillis()
                    ));
                }

                finalPity = new GachaPityState(pity5, pity4, guaranteed5);
            }

            List<GachaRollResult> immutableResults = Collections.unmodifiableList(results);
            return storage.saveGachaPity(playerUuid, banner.pityPoolId(), finalPity)
                    .thenApply(_ -> {
                        NoctoEventBus.CORE.post(new GachaEvents.PostGachaRollEvent(playerUuid, banner.bannerId(), immutableResults));
                        return immutableResults;
                    });
        });
    }

    public void evictPlayerLock(UUID playerUuid) {
        playerLocks.remove(playerUuid);
    }

    private static String pickReward(GachaBanner banner, int rarity, boolean wonFeatured) {
        List<String> pool = switch (rarity) {
            case 5 -> wonFeatured ? banner.featured5StarIds() : banner.standard5StarIds();
            case 4 -> banner.pool4StarIds();
            default -> banner.pool3StarIds();
        };
        if (pool.size() == 1) {
            return pool.getFirst();
        }
        long rnd = Long.remainderUnsigned(NoctoNativeBridge.nextCsprngLong(), pool.size());
        return pool.get((int) rnd);
    }
}
