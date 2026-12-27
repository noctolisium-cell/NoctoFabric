package com.noctolisium.noctofabric.api.gacha;

/**
 * Результат одной серверной крутки гачи.
 */
public record GachaRollResult(
        String bannerId,
        String pityPoolId,
        int rarity,
        boolean wonFeatured,
        String rewardId,
        int newPity5,
        int newPity4,
        boolean newGuaranteed5,
        long timestampMillis
) {}
