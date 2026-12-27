package com.noctolisium.noctofabric.api.combat.formula;

import com.noctolisium.noctofabric.api.combat.CombatReactionType;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

/**
 * Подключаемая таблица элементальных и физических реакций (Strategy SPI).
 * Позволяет контент-модам в 1 строку менять множители Arts Burst/Reaction, силу дебаффов
 * или выборочно отключать отдельные реакции под свой жанр (Endfield / Genshin / Souls / Vanilla+).
 */
public interface ReactionTable {

    default boolean isReactionEnabled(CombatReactionType reaction) {
        return reaction != null;
    }

    default double artsBurstMultiplier(NoctoDamageType element, int stacks) {
        return 1.20 + 0.15 * Math.max(0, stacks - 1);
    }

    default double artsReactionMultiplier(CombatReactionType reaction, int consumedStacks) {
        int s = Math.clamp(consumedStacks, 1, 4);
        return switch (reaction) {
            case COMBUSTION -> 0.90 + 0.25 * s;
            case ELECTRIFICATION -> 0.85 + 0.20 * s;
            case SOLIDIFICATION -> 0.75 + 0.20 * s;
            case CORROSION -> 0.80 + 0.20 * s;
            default -> 1.0 + 0.20 * s;
        };
    }

    default double electrificationArtsDamageBonus() {
        return 0.25;
    }

    default double corrosionResistanceOffset() {
        return -0.20;
    }

    default double breachPhysicalDamageBonus() {
        return 0.25;
    }

    ReactionTable DEFAULT_ENDFIELD = new ReactionTable() {};
}
