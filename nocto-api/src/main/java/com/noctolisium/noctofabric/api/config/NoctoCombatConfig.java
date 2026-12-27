package com.noctolisium.noctofabric.api.config;

/**
 * Простая точка переключения боевой системы брони в 1 строку для сторонних модов и UI-кнопок.
 * Пример в моде разработчика:
 *   NoctoCombatConfig.useAttributeArmor(); // Полный переход на атрибуты + артефакты (модель Endfield)
 *   NoctoCombatConfig.useVanillaArmor();   // Возврат к ванильной броне Minecraft
 */
public final class NoctoCombatConfig {
    private static volatile DefenseMode activeDefenseMode = DefenseMode.VANILLA_BRIDGE;

    private NoctoCombatConfig() {}

    public static DefenseMode getDefenseMode() {
        return activeDefenseMode;
    }

    public static void setDefenseMode(DefenseMode mode) {
        if (mode != null) {
            activeDefenseMode = mode;
        }
    }

    public static void useAttributeArmor() {
        activeDefenseMode = DefenseMode.ATTRIBUTE_ONLY;
    }

    public static void useVanillaArmor() {
        activeDefenseMode = DefenseMode.VANILLA_BRIDGE;
    }

    public static void useHybridArmor() {
        activeDefenseMode = DefenseMode.HYBRID;
    }
}
