package com.noctolisium.noctofabric.api.world;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ядровая конфигурация дальности трекинга (видимости) сущностей и мировых боссов.
 * Позволяет мировым боссам на огромной карте оставаться видимыми за 256+ блоков (16+ чанков)
 * вместо ванильного лимита в 64–80 блоков.
 *
 * Пример в 1 строку:
 *   NoctoTrackingConfig.markAsWorldBoss("mymod:echo_colossus");
 *   NoctoTrackingConfig.setTrackingChunks("mymod:sky_leviathan", 24);
 */
public final class NoctoTrackingConfig {
    private static volatile boolean enabled = true;
    private static volatile int defaultBossTrackingChunks = 16; // 256 блоков
    private static final Map<String, Integer> OVERRIDES_BY_ENTITY_ID = new ConcurrentHashMap<>();
    private static final Set<String> WORLD_BOSS_IDS = ConcurrentHashMap.newKeySet();

    static {
        WORLD_BOSS_IDS.add("minecraft:ender_dragon");
        WORLD_BOSS_IDS.add("minecraft:wither");
        WORLD_BOSS_IDS.add("minecraft:warden");
        WORLD_BOSS_IDS.add("minecraft:elder_guardian");
    }

    private NoctoTrackingConfig() {}

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setDefaultBossTrackingChunks(int chunks) {
        defaultBossTrackingChunks = Math.clamp(chunks, 4, 64);
    }

    public static int defaultBossTrackingChunks() {
        return defaultBossTrackingChunks;
    }

    public static void markAsWorldBoss(String entityTypeId) {
        if (entityTypeId != null && !entityTypeId.isBlank()) {
            WORLD_BOSS_IDS.add(entityTypeId.trim().toLowerCase());
        }
    }

    public static void setTrackingChunks(String entityTypeId, int chunks) {
        if (entityTypeId != null && !entityTypeId.isBlank()) {
            OVERRIDES_BY_ENTITY_ID.put(entityTypeId.trim().toLowerCase(), Math.clamp(chunks, 1, 64));
        }
    }

    public static int resolveTrackingChunks(String entityTypeId, int vanillaChunks) {
        if (!enabled || entityTypeId == null) {
            return vanillaChunks;
        }
        String key = entityTypeId.toLowerCase();
        Integer exact = OVERRIDES_BY_ENTITY_ID.get(key);
        if (exact != null) {
            return exact;
        }
        if (WORLD_BOSS_IDS.contains(key)) {
            return Math.max(vanillaChunks, defaultBossTrackingChunks);
        }
        return vanillaChunks;
    }

    public static Map<String, Integer> allOverrides() {
        return Collections.unmodifiableMap(OVERRIDES_BY_ENTITY_ID);
    }

    public static Set<String> allWorldBossIds() {
        return Collections.unmodifiableSet(WORLD_BOSS_IDS);
    }
}
