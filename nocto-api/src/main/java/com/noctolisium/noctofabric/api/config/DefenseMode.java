package com.noctolisium.noctofabric.api.config;

/**
 * Режим расчёта брони/защиты в ядре NoctoFabric.
 * Переключается одной строкой в config/noctofabric.toml (defense_mode).
 */
public enum DefenseMode {
    /**
     * Чистая RPG/Endfield-модель: ванильная броня и чары защиты Minecraft игнорируются.
     * Работают только стоковые статы сущности + артефакты + классовые ветки из NoctoEntityStatsRegistry.
     */
    ATTRIBUTE_ONLY,

    /**
     * Мост совместимости с ванильной бронёй: защита берётся из LivingEntity#getArmorValue() * 5.0.
     */
    VANILLA_BRIDGE,

    /**
     * Гибрид: складывает ванильную броню (armor * 5.0) и атрибутную защиту от артефактов/веток.
     */
    HYBRID;

    public static DefenseMode parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return ATTRIBUTE_ONLY;
        }
        return switch (raw.trim().toLowerCase()) {
            case "vanilla", "vanilla_bridge" -> VANILLA_BRIDGE;
            case "hybrid" -> HYBRID;
            default -> ATTRIBUTE_ONLY;
        };
    }
}
