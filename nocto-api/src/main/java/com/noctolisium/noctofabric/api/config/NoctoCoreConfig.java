package com.noctolisium.noctofabric.api.config;

/**
 * Модульные переключатели ядра NoctoFabric.
 * Позволяют сторонним серверам и сборкам включать только нужные подсистемы.
 */
public record NoctoCoreConfig(
        boolean enableRustNative,
        boolean enableCoreDamageOverhaul,
        boolean enableClassSkillTrees,
        boolean enableGachaEngine,
        boolean remapVanillaDamageTypes,
        DefenseMode defenseMode,
        String storageBackend // "sqlite" | "postgresql" | "mysql" | "custom"
) {
    public static NoctoCoreConfig defaults() {
        return new NoctoCoreConfig(
                true,
                false,
                true,
                true,
                false,
                DefenseMode.VANILLA_BRIDGE,
                "sqlite"
        );
    }
}
