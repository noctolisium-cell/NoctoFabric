package com.noctolisium.noctofabric.api.render;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Публичный реестр источников динамического освещения NoctoFabric (вшит по умолчанию в ядро).
 * Контент-моды могут одной строкой регистрировать свечение для кастомного оружия, фонарей,
 * снарядов, боссов и стихийных эффектов без написания миксинов.
 */
public final class NoctoDynamicLightRegistry {
    private static final Map<String, Integer> ITEM_LIGHTS = new ConcurrentHashMap<>();
    private static final Map<String, Integer> ENTITY_LIGHTS = new ConcurrentHashMap<>();
    private static final Map<NoctoDamageType, Integer> ELEMENT_WEAPON_LIGHTS = new ConcurrentHashMap<>();

    static {
        // Встроенные ванильные предметы-источники света (0..15)
        registerItemLight("minecraft:torch", 14);
        registerItemLight("minecraft:soul_torch", 10);
        registerItemLight("minecraft:redstone_torch", 7);
        registerItemLight("minecraft:copper_torch", 14);
        registerItemLight("minecraft:lantern", 15);
        registerItemLight("minecraft:soul_lantern", 10);
        registerItemLight("minecraft:glowstone", 15);
        registerItemLight("minecraft:glowstone_dust", 8);
        registerItemLight("minecraft:shroomlight", 15);
        registerItemLight("minecraft:sea_lantern", 15);
        registerItemLight("minecraft:jack_o_lantern", 15);
        registerItemLight("minecraft:lava_bucket", 15);
        registerItemLight("minecraft:campfire", 15);
        registerItemLight("minecraft:soul_campfire", 10);
        registerItemLight("minecraft:end_rod", 14);
        registerItemLight("minecraft:beacon", 15);
        registerItemLight("minecraft:conduit", 15);
        registerItemLight("minecraft:blaze_rod", 10);
        registerItemLight("minecraft:blaze_powder", 8);
        registerItemLight("minecraft:magma_cream", 8);
        registerItemLight("minecraft:magma_block", 6);
        registerItemLight("minecraft:glow_berries", 12);
        registerItemLight("minecraft:glow_ink_sac", 9);
        registerItemLight("minecraft:glow_item_frame", 9);
        registerItemLight("minecraft:crying_obsidian", 10);
        registerItemLight("minecraft:amethyst_cluster", 5);
        registerItemLight("minecraft:ochre_froglight", 15);
        registerItemLight("minecraft:verdant_froglight", 15);
        registerItemLight("minecraft:pearlescent_froglight", 15);
        registerItemLight("minecraft:copper_bulb", 15);
        registerItemLight("minecraft:enchanted_golden_apple", 10);
        registerItemLight("minecraft:nether_star", 14);
        registerItemLight("minecraft:spectral_arrow", 10);

        // Встроенные сущности-источники света
        registerEntityLight("minecraft:blaze", 12);
        registerEntityLight("minecraft:magma_cube", 8);
        registerEntityLight("minecraft:glow_squid", 12);
        registerEntityLight("minecraft:allay", 10);
        registerEntityLight("minecraft:spectral_arrow", 10);
        registerEntityLight("minecraft:small_fireball", 14);
        registerEntityLight("minecraft:fireball", 15);
        registerEntityLight("minecraft:dragon_fireball", 13);
        registerEntityLight("minecraft:tnt", 12);
        registerEntityLight("minecraft:end_crystal", 12);

        // Стихийное свечение RPG-оружия с компонентом noctofabric:damage_element
        registerWeaponElementLight(NoctoDamageType.HEAT, 11);
        registerWeaponElementLight(NoctoDamageType.ELECTRIC, 10);
        registerWeaponElementLight(NoctoDamageType.AETHER, 12);
        registerWeaponElementLight(NoctoDamageType.CRYO, 8);
        registerWeaponElementLight(NoctoDamageType.NATURE, 7);
    }

    private NoctoDynamicLightRegistry() {}

    public static void registerItemLight(String itemId, int luminance) {
        if (itemId == null || itemId.isBlank()) {
            return;
        }
        ITEM_LIGHTS.put(itemId.trim().toLowerCase(), Math.clamp(luminance, 0, 15));
    }

    public static void registerEntityLight(String entityId, int luminance) {
        if (entityId == null || entityId.isBlank()) {
            return;
        }
        ENTITY_LIGHTS.put(entityId.trim().toLowerCase(), Math.clamp(luminance, 0, 15));
    }

    public static void registerWeaponElementLight(NoctoDamageType element, int luminance) {
        if (element == null) {
            return;
        }
        ELEMENT_WEAPON_LIGHTS.put(element, Math.clamp(luminance, 0, 15));
    }

    public static int getItemLuminance(String itemId) {
        if (itemId == null) {
            return 0;
        }
        return ITEM_LIGHTS.getOrDefault(itemId.toLowerCase(), 0);
    }

    public static int getEntityLuminance(String entityId) {
        if (entityId == null) {
            return 0;
        }
        return ENTITY_LIGHTS.getOrDefault(entityId.toLowerCase(), 0);
    }

    public static int getWeaponElementLuminance(NoctoDamageType element) {
        if (element == null) {
            return 0;
        }
        return ELEMENT_WEAPON_LIGHTS.getOrDefault(element, 0);
    }
}
