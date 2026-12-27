package com.noctolisium.noctofabric.api.weapon;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.item.ItemRarityTier;

/**
 * Предвычисленный и закэшированный снимок финальных боевых статов оружия для нулевых аллокаций при ударе.
 */
public record ResolvedWeaponStats(
        String archetypeId,
        String weaponClass,
        ItemRarityTier rarity,
        NoctoDamageType damageType,
        int level,
        int refineRank,
        double finalAtk,
        double critChance,
        double critMultiplier,
        double attackSpeed,
        double staggerMultiplier,
        String hitboxShape,
        double hitboxRange,
        double hitboxWidth,
        double hitboxAngleDeg
) {}
