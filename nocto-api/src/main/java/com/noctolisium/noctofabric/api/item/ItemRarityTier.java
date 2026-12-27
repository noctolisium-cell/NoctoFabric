package com.noctolisium.noctofabric.api.item;

/**
 * Редкость предмета для нативного компонента noctofabric:rarity_tier.
 */
public enum ItemRarityTier {
    COMMON(1, 0xB0B7C3),
    UNCOMMON(2, 0x4ADE80),
    RARE(3, 0x38BDF8),
    EPIC(4, 0xC084FC),
    LEGENDARY(5, 0xFBBF24),
    MYTHIC(6, 0xFB7185);

    private final int stars;
    private final int rgbColor;

    ItemRarityTier(int stars, int rgbColor) {
        this.stars = stars;
        this.rgbColor = rgbColor;
    }

    public int stars() {
        return stars;
    }

    public int rgbColor() {
        return rgbColor;
    }

    public static ItemRarityTier fromStars(int stars) {
        for (ItemRarityTier tier : values()) {
            if (tier.stars == stars) {
                return tier;
            }
        }
        return COMMON;
    }

    public static ItemRarityTier parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return COMMON;
        }
        try {
            return valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return COMMON;
        }
    }
}
