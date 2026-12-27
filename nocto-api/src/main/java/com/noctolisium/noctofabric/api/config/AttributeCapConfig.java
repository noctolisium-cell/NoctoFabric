package com.noctolisium.noctofabric.api.config;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Управление потолками ванильных и кастомных RangedAttribute в ядре NoctoFabric.
 * По умолчанию снимает жёсткие ванильные лимиты Minecraft (HP 1024, броня 30, урон 2048 и др.)
 * до безопасных RPG-значений, не вызывающих переполнение float в сетевых пакетах.
 *
 * Сторонний мод может в 1 строку задать свой потолок:
 *   AttributeCapConfig.setMax("max_health", 50_000_000.0);
 */
public final class AttributeCapConfig {
    private static volatile boolean enabled = true;
    private static final Map<String, Double> MAX_OVERRIDES = new ConcurrentHashMap<>();
    private static final Map<String, Double> MIN_OVERRIDES = new ConcurrentHashMap<>();

    static {
        // Ключи нормализованы без префиксов "attribute.name." и "generic."
        MAX_OVERRIDES.put("max_health", 1_000_000_000.0);
        MAX_OVERRIDES.put("max_absorption", 1_000_000_000.0);
        MAX_OVERRIDES.put("attack_damage", 1_000_000_000.0);
        MAX_OVERRIDES.put("armor", 1_000_000.0);
        MAX_OVERRIDES.put("armor_toughness", 1_000_000.0);
        MAX_OVERRIDES.put("attack_speed", 1024.0);
        MAX_OVERRIDES.put("movement_speed", 1024.0);
        MAX_OVERRIDES.put("flying_speed", 1024.0);
        MAX_OVERRIDES.put("luck", 1024.0);
    }

    private AttributeCapConfig() {}

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setMax(String attributeKey, double maxValue) {
        if (attributeKey != null && !attributeKey.isBlank() && !Double.isNaN(maxValue)) {
            MAX_OVERRIDES.put(normalizeKey(attributeKey), maxValue);
        }
    }

    public static void setMin(String attributeKey, double minValue) {
        if (attributeKey != null && !attributeKey.isBlank() && !Double.isNaN(minValue)) {
            MIN_OVERRIDES.put(normalizeKey(attributeKey), minValue);
        }
    }

    public static double resolveMax(String descriptionId, double vanillaMax) {
        if (!enabled || descriptionId == null) {
            return vanillaMax;
        }
        Double override = MAX_OVERRIDES.get(normalizeKey(descriptionId));
        return override != null ? Math.max(vanillaMax, override) : vanillaMax;
    }

    public static double resolveMin(String descriptionId, double vanillaMin) {
        if (!enabled || descriptionId == null) {
            return vanillaMin;
        }
        Double override = MIN_OVERRIDES.get(normalizeKey(descriptionId));
        return override != null ? Math.min(vanillaMin, override) : vanillaMin;
    }

    private static String normalizeKey(String raw) {
        String k = raw.trim().toLowerCase();
        if (k.startsWith("attribute.name.")) {
            k = k.substring("attribute.name.".length());
        }
        if (k.startsWith("generic.")) {
            k = k.substring("generic.".length());
        }
        if (k.startsWith("player.")) {
            k = k.substring("player.".length());
        }
        return k;
    }
}
