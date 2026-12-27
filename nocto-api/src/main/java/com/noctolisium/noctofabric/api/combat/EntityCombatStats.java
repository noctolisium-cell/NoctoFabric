package com.noctolisium.noctofabric.api.combat;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.skill.StatModifier;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Атрибутный боевой профиль сущности (модель Endfield):
 * стоковые статы персонажа/моба + именованные источники модификаторов (артефакты, сеты, ветка скиллов, баффы).
 * Любой контент-мод вешает/снимает бонусы по sourceId (например, "artifact:slot_1", "skilltree:echo_blade").
 */
public final class EntityCombatStats {
    private final Map<String, Double> stockStats = new HashMap<>();
    private final Map<NoctoDamageType, Double> stockResistances = new EnumMap<>(NoctoDamageType.class);
    private final Map<String, List<StatModifier>> modifierSources = new HashMap<>();

    // Кэшированные итоговые значения (пересчитываются только при смене экипировки/ветки/баффов)
    private volatile double cachedDefense = 0.0;
    private volatile double cachedAtk = 10.0;
    private volatile double cachedCritChance = 0.05;
    private volatile double cachedCritMultiplier = 1.5;
    private volatile double cachedArmorPenPct = 0.0;
    private volatile double cachedFlatPen = 0.0;
    private final Map<NoctoDamageType, Double> cachedResistances = new EnumMap<>(NoctoDamageType.class);

    public EntityCombatStats() {
        stockStats.put("defense", 0.0);
        stockStats.put("atk", 10.0);
        stockStats.put("crit_chance", 0.05);
        stockStats.put("crit_multiplier", 1.5);
        stockStats.put("armor_pen_pct", 0.0);
        stockStats.put("flat_pen", 0.0);
        recalculate();
    }

    public synchronized void setStockStat(String statKey, double value) {
        stockStats.put(statKey, value);
        recalculate();
    }

    public synchronized void setStockResistance(NoctoDamageType type, double resistancePct) {
        if (type != null && !type.ignoresAllResistances()) {
            stockResistances.put(type, resistancePct);
            recalculate();
        }
    }

    /**
     * Заменяет все модификаторы от указанного источника (например, слота артефакта или классовой ветки).
     */
    public synchronized void setSourceModifiers(String sourceId, List<StatModifier> modifiers) {
        if (modifiers == null || modifiers.isEmpty()) {
            modifierSources.remove(sourceId);
        } else {
            modifierSources.put(sourceId, new ArrayList<>(modifiers));
        }
        recalculate();
    }

    public synchronized void removeSource(String sourceId) {
        if (modifierSources.remove(sourceId) != null) {
            recalculate();
        }
    }

    public synchronized void recalculate() {
        Map<String, Double> flat = new HashMap<>();
        Map<String, Double> pctAdd = new HashMap<>();
        Map<String, Double> pctMult = new HashMap<>();

        for (List<StatModifier> list : modifierSources.values()) {
            for (StatModifier mod : list) {
                switch (mod.operation()) {
                    case FLAT -> flat.merge(mod.statKey(), mod.valuePerRank(), Double::sum);
                    case PERCENT_ADD -> pctAdd.merge(mod.statKey(), mod.valuePerRank(), Double::sum);
                    case PERCENT_MULT -> pctMult.merge(mod.statKey(), 1.0 + mod.valuePerRank(), (a, b) -> a * b);
                }
            }
        }

        cachedDefense = Math.max(0.0, resolve("defense", flat, pctAdd, pctMult));
        cachedAtk = Math.max(0.0, resolve("atk", flat, pctAdd, pctMult));
        cachedCritChance = Math.clamp(resolve("crit_chance", flat, pctAdd, pctMult), 0.0, 1.0);
        cachedCritMultiplier = Math.max(1.0, resolve("crit_multiplier", flat, pctAdd, pctMult));
        cachedArmorPenPct = Math.clamp(resolve("armor_pen_pct", flat, pctAdd, pctMult), 0.0, 1.0);
        cachedFlatPen = Math.max(0.0, resolve("flat_pen", flat, pctAdd, pctMult));

        double allResBonus = flat.getOrDefault("res_all", 0.0);
        for (NoctoDamageType type : NoctoDamageType.values()) {
            if (type.ignoresAllResistances()) {
                cachedResistances.put(type, 0.0);
                continue;
            }
            double baseRes = stockResistances.getOrDefault(type, 0.0);
            double specificBonus = flat.getOrDefault("res_" + type.key(), 0.0);
            double artsBonus = type.isArts() ? flat.getOrDefault("res_arts", 0.0) : 0.0;
            cachedResistances.put(type, Math.clamp(baseRes + specificBonus + artsBonus + allResBonus, -1.0, 0.90));
        }
    }

    private double resolve(String key, Map<String, Double> flat, Map<String, Double> pctAdd, Map<String, Double> pctMult) {
        double base = stockStats.getOrDefault(key, 0.0);
        return (base + flat.getOrDefault(key, 0.0))
                * (1.0 + pctAdd.getOrDefault(key, 0.0))
                * pctMult.getOrDefault(key, 1.0);
    }

    public double defense() {
        return cachedDefense;
    }

    public double atk() {
        return cachedAtk;
    }

    public double critChance() {
        return cachedCritChance;
    }

    public double critMultiplier() {
        return cachedCritMultiplier;
    }

    public double armorPenPct() {
        return cachedArmorPenPct;
    }

    public double flatPen() {
        return cachedFlatPen;
    }

    public double resistance(NoctoDamageType type) {
        if (type == null || type.ignoresAllResistances()) {
            return 0.0;
        }
        return cachedResistances.getOrDefault(type, 0.0);
    }
}
