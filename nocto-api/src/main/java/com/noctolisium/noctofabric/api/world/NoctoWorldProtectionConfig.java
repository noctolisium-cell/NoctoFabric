package com.noctolisium.noctofabric.api.world;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Публичный 1-строчный API управления Read-Only / Copy-on-Write защитой измерений.
 * Пример:
 *   NoctoWorldProtectionConfig.setMode("minecraft:overworld", WorldPersistenceMode.READ_ONLY);
 *   NoctoWorldProtectionConfig.setMode("noctofabric:capital_hub", WorldPersistenceMode.COPY_ON_WRITE);
 */
public final class NoctoWorldProtectionConfig {
    private static final Map<String, WorldPersistenceMode> DIMENSION_MODES = new ConcurrentHashMap<>();

    private NoctoWorldProtectionConfig() {}

    public static void setMode(String dimensionId, WorldPersistenceMode mode) {
        if (dimensionId == null || dimensionId.isBlank()) {
            return;
        }
        String key = dimensionId.trim().toLowerCase();
        if (mode == null || mode == WorldPersistenceMode.NORMAL) {
            DIMENSION_MODES.remove(key);
        } else {
            DIMENSION_MODES.put(key, mode);
        }
    }

    public static WorldPersistenceMode getMode(String dimensionId) {
        if (dimensionId == null) {
            return WorldPersistenceMode.NORMAL;
        }
        return DIMENSION_MODES.getOrDefault(dimensionId.toLowerCase(), WorldPersistenceMode.NORMAL);
    }

    /**
     * Возвращает true, если запись чанков в базовые .mca файлы диска запрещена (READ_ONLY или COPY_ON_WRITE).
     */
    public static boolean isDiskWriteBlocked(String dimensionId) {
        WorldPersistenceMode mode = getMode(dimensionId);
        return mode == WorldPersistenceMode.READ_ONLY || mode == WorldPersistenceMode.COPY_ON_WRITE;
    }

    public static boolean isCopyOnWrite(String dimensionId) {
        return getMode(dimensionId) == WorldPersistenceMode.COPY_ON_WRITE;
    }

    public static Map<String, WorldPersistenceMode> allConfiguredModes() {
        return Collections.unmodifiableMap(DIMENSION_MODES);
    }

    public static void clearAll() {
        DIMENSION_MODES.clear();
    }
}
