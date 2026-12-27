package com.noctolisium.noctofabric.api.world;

/**
 * Битовые флаги поведения пространственных зон (NoctoZoneEngine).
 */
public enum ZoneFlag {
    NO_PVP(1 << 0),
    NO_BLOCK_BREAK(1 << 1),
    NO_BLOCK_PLACE(1 << 2),
    NO_MOB_SPAWN(1 << 3),
    SAFE_ZONE(1 << 4),
    BOSS_ARENA(1 << 5),
    HEAL_AURA(1 << 6),
    FLIGHT_ALLOWED(1 << 7);

    private final int bit;

    ZoneFlag(int bit) {
        this.bit = bit;
    }

    public int bit() {
        return bit;
    }

    public static int maskOf(ZoneFlag... flags) {
        int mask = 0;
        if (flags != null) {
            for (ZoneFlag f : flags) {
                if (f != null) {
                    mask |= f.bit;
                }
            }
        }
        return mask;
    }

    public static int parseCsvMask(String csv) {
        if (csv == null || csv.isBlank()) {
            return 0;
        }
        int mask = 0;
        for (String token : csv.split(",")) {
            String name = token.trim().toUpperCase();
            if (name.isEmpty()) {
                continue;
            }
            try {
                mask |= valueOf(name).bit;
            } catch (IllegalArgumentException ignored) {
                // Игнорируем неизвестные флаги
            }
        }
        return mask;
    }
}
