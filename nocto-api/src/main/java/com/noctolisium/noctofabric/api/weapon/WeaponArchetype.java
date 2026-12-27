package com.noctolisium.noctofabric.api.weapon;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.item.ItemRarityTier;

import java.util.List;

/**
 * Иммутабельный Flyweight-архетип оружия (загружается из data/<ns>/nocto_weapons/*.json или API).
 * Позволяет иметь тысячи уникальных оружий без раздувания реестра предметов и без дублирования статов в ItemStack.
 */
public record WeaponArchetype(
        String archetypeId,
        String weaponClass,
        ItemRarityTier rarity,
        NoctoDamageType damageType,
        double baseAtk,
        double atkPerLevel,
        double critChance,
        double critMultiplier,
        double attackSpeed,
        double staggerMultiplier,
        String hitboxShape,
        double hitboxRange,
        double hitboxWidth,
        double hitboxAngleDeg,
        List<String> tags
) {
    public WeaponArchetype {
        if (archetypeId == null || archetypeId.isBlank()) {
            throw new IllegalArgumentException("archetypeId must not be blank");
        }
        weaponClass = (weaponClass == null || weaponClass.isBlank()) ? "sword" : weaponClass;
        rarity = (rarity == null) ? ItemRarityTier.COMMON : rarity;
        damageType = (damageType == null) ? NoctoDamageType.PHYSICAL : damageType;
        critMultiplier = critMultiplier <= 0.0 ? 1.5 : critMultiplier;
        attackSpeed = attackSpeed <= 0.0 ? 1.0 : attackSpeed;
        staggerMultiplier = staggerMultiplier <= 0.0 ? 1.0 : staggerMultiplier;
        hitboxShape = (hitboxShape == null || hitboxShape.isBlank()) ? "OBB" : hitboxShape.toUpperCase();
        hitboxRange = hitboxRange <= 0.0 ? 3.2 : hitboxRange;
        hitboxWidth = hitboxWidth <= 0.0 ? 1.2 : hitboxWidth;
        hitboxAngleDeg = hitboxAngleDeg <= 0.0 ? 90.0 : hitboxAngleDeg;
        tags = tags == null ? List.of() : List.copyOf(tags);
    }
}
