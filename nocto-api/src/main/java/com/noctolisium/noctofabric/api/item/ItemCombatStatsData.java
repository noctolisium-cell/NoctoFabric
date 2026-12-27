package com.noctolisium.noctofabric.api.item;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Данные боевых характеристик, прикрепляемые к любому предмету через нативный DataComponentType (noctofabric:combat_stats).
 * Контент-моды и датапаки могут задавать плоские (flat) и процентные (percent) бонусы в JSON без кода:
 *   atk, defense, max_hp, crit_chance, crit_multiplier, armor_pen_pct, flat_pen,
 *   res_physical, res_heat, res_electric, res_cryo, res_nature, res_aether.
 */
public record ItemCombatStatsData(
        Map<String, Double> flatStats,
        Map<String, Double> percentStats
) {
    public static final ItemCombatStatsData EMPTY = new ItemCombatStatsData(Map.of(), Map.of());

    public ItemCombatStatsData {
        flatStats = flatStats == null || flatStats.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(flatStats));
        percentStats = percentStats == null || percentStats.isEmpty()
                ? Map.of()
                : Collections.unmodifiableMap(new LinkedHashMap<>(percentStats));
    }

    public boolean isEmpty() {
        return flatStats.isEmpty() && percentStats.isEmpty();
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<String, Double> flat = new LinkedHashMap<>();
        private final Map<String, Double> percent = new LinkedHashMap<>();

        public Builder flat(String statKey, double value) {
            if (statKey != null && !statKey.isBlank() && value != 0.0) {
                flat.put(statKey.trim().toLowerCase(), value);
            }
            return this;
        }

        public Builder percent(String statKey, double value) {
            if (statKey != null && !statKey.isBlank() && value != 0.0) {
                percent.put(statKey.trim().toLowerCase(), value);
            }
            return this;
        }

        public ItemCombatStatsData build() {
            return new ItemCombatStatsData(flat, percent);
        }
    }
}
