package com.noctolisium.noctofabric.core.weapon;

import com.noctolisium.noctofabric.api.weapon.ResolvedWeaponStats;
import com.noctolisium.noctofabric.api.weapon.WeaponArchetype;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Flyweight-реестр и zero-allocation кэш статов для тысяч оружий:
 *  - Контент-моды регистрируют тысячи оружий через JSON (data/<ns>/nocto_weapons/*.json) или API
 *    при минимуме зарегистрированных Minecraft Item (например, 1 базовый Item на класс оружия + DataComponent noctofabric:weapon_archetype).
 *  - Повторные вычисления статов (уровень + пробуждение + аффиксы) кэшируются в ограниченном lock-free кэше.
 */
public final class NoctoWeaponRegistry {
    private static final int MAX_CACHE_ENTRIES = 16_384;

    private static final Map<String, WeaponArchetype> BY_ID = new ConcurrentHashMap<>();
    private static final Map<String, Integer> COMPACT_IDS = new ConcurrentHashMap<>();
    private static final AtomicInteger NEXT_COMPACT_ID = new AtomicInteger(1);

    private static final Map<Long, ResolvedWeaponStats> STAT_CACHE = new ConcurrentHashMap<>();
    private static final AtomicLong CACHE_HITS = new AtomicLong(0L);
    private static final AtomicLong CACHE_MISSES = new AtomicLong(0L);

    private NoctoWeaponRegistry() {}

    public static void register(WeaponArchetype archetype) {
        if (archetype == null) {
            return;
        }
        BY_ID.put(archetype.archetypeId(), archetype);
        COMPACT_IDS.computeIfAbsent(archetype.archetypeId(), k -> NEXT_COMPACT_ID.getAndIncrement());
        invalidateCache();
    }

    public static WeaponArchetype get(String archetypeId) {
        return archetypeId == null ? null : BY_ID.get(archetypeId);
    }

    public static Map<String, WeaponArchetype> allArchetypes() {
        return Collections.unmodifiableMap(BY_ID);
    }

    public static int archetypeCount() {
        return BY_ID.size();
    }

    /**
     * Возвращает кэшированный снимок финальных статов оружия без аллокаций и парсинга на каждый удар.
     *
     * @param archetypeId   ID архетипа (из DataComponent noctofabric:weapon_archetype)
     * @param level         уровень прокачки оружия (>= 1)
     * @param refineRank    ранг пробуждения/заточки (0..10)
     * @param flatAtkBonus  суммарный плоский бонус ATK от аффиксов/самоцветов
     * @param pctAtkBonus   суммарный % бонус ATK (например, 0.25 = +25%)
     * @param affixHash     хэш аффиксов (0 если без аффиксов)
     */
    public static ResolvedWeaponStats resolve(
            String archetypeId,
            int level,
            int refineRank,
            double flatAtkBonus,
            double pctAtkBonus,
            int affixHash
    ) {
        WeaponArchetype arch = get(archetypeId);
        if (arch == null) {
            return null;
        }

        int safeLevel = Math.max(1, Math.min(level, 1000));
        int safeRefine = Math.max(0, Math.min(refineRank, 63));
        Integer cid = COMPACT_IDS.get(archetypeId);
        long cacheKey = packCacheKey(cid != null ? cid : 0, safeLevel, safeRefine, affixHash);

        if (affixHash == 0 && flatAtkBonus == 0.0 && pctAtkBonus == 0.0) {
            ResolvedWeaponStats cached = STAT_CACHE.get(cacheKey);
            if (cached != null) {
                CACHE_HITS.incrementAndGet();
                return cached;
            }
        }

        CACHE_MISSES.incrementAndGet();
        double scaledAtk = arch.baseAtk() + arch.atkPerLevel() * (safeLevel - 1);
        double refineMult = 1.0 + safeRefine * 0.06;
        double finalAtk = (scaledAtk * refineMult + flatAtkBonus) * (1.0 + pctAtkBonus);

        ResolvedWeaponStats resolved = new ResolvedWeaponStats(
                arch.archetypeId(),
                arch.weaponClass(),
                arch.rarity(),
                arch.damageType(),
                safeLevel,
                safeRefine,
                finalAtk,
                arch.critChance(),
                arch.critMultiplier(),
                arch.attackSpeed(),
                arch.staggerMultiplier(),
                arch.hitboxShape(),
                arch.hitboxRange(),
                arch.hitboxWidth(),
                arch.hitboxAngleDeg()
        );

        if (affixHash == 0 && flatAtkBonus == 0.0 && pctAtkBonus == 0.0) {
            if (STAT_CACHE.size() >= MAX_CACHE_ENTRIES) {
                STAT_CACHE.clear();
            }
            STAT_CACHE.put(cacheKey, resolved);
        }
        return resolved;
    }

    public static void invalidateCache() {
        STAT_CACHE.clear();
    }

    public static int cacheSize() {
        return STAT_CACHE.size();
    }

    public static double cacheHitRatePercent() {
        long hits = CACHE_HITS.get();
        long total = hits + CACHE_MISSES.get();
        return total == 0 ? 100.0 : (hits * 100.0) / total;
    }

    private static long packCacheKey(int compactId, int level, int refine, int affixHash) {
        return (((long) compactId & 0xFFFFFL) << 44)
                | (((long) level & 0xFFFL) << 32)
                | (((long) refine & 0x3FL) << 26)
                | ((long) affixHash & 0x3FFFFFFL);
    }
}
