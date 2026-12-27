package com.noctolisium.noctofabric.api.skill;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Иммутабельный кэш итоговых характеристик игрока после пересчёта классовой ветки.
 */
public final class ComputedStatProfile {
    public static final ComputedStatProfile EMPTY = new ComputedStatProfile(Map.of());

    private final Map<String, Double> stats;

    public ComputedStatProfile(Map<String, Double> stats) {
        this.stats = Collections.unmodifiableMap(new HashMap<>(stats));
    }

    public double get(String statKey, double defaultValue) {
        return stats.getOrDefault(statKey, defaultValue);
    }

    public Map<String, Double> asMap() {
        return stats;
    }
}
