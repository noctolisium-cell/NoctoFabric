package com.noctolisium.noctofabric.api.damage;

/**
 * Ядровые типы урона NoctoFabric по модели Arknights: Endfield + Чистый урон (True Damage).
 * Коды nativeId синхронизированы с нативным Rust-движком nocto-native.
 */
public enum NoctoDamageType {
    // Физический урон (статусы: Vulnerable -> Crush / Breach / Lift / Knock Down)
    PHYSICAL(0, "physical", Category.PHYSICAL),

    // Arts (стихийный урон: Inflictions -> Bursts & Reactions)
    HEAT(10, "heat", Category.ARTS),           // Combustion (DoT)
    ELECTRIC(11, "electric", Category.ARTS),   // Electrification (+Arts DMG taken)
    CRYO(12, "cryo", Category.ARTS),           // Solidification (Freeze -> Shatter)
    NATURE(13, "nature", Category.ARTS),       // Corrosion (снижение всех резистов)

    // Aether (третья категория урона Endfield)
    AETHER(20, "aether", Category.AETHER),

    // Чистый урон: проходит сквозь защиту и все сопротивления
    TRUE_DAMAGE(99, "true_damage", Category.TRUE);

    public enum Category {
        PHYSICAL,
        ARTS,
        AETHER,
        TRUE
    }

    private final int nativeId;
    private final String key;
    private final Category category;

    NoctoDamageType(int nativeId, String key, Category category) {
        this.nativeId = nativeId;
        this.key = key;
        this.category = category;
    }

    public int nativeId() {
        return nativeId;
    }

    public String key() {
        return key;
    }

    public Category category() {
        return category;
    }

    public boolean isArts() {
        return category == Category.ARTS;
    }

    public boolean isPhysical() {
        return category == Category.PHYSICAL;
    }

    public boolean ignoresAllResistances() {
        return this == TRUE_DAMAGE;
    }

    public static NoctoDamageType fromNativeId(int nativeId) {
        for (NoctoDamageType type : values()) {
            if (type.nativeId == nativeId) {
                return type;
            }
        }
        return PHYSICAL;
    }
}
