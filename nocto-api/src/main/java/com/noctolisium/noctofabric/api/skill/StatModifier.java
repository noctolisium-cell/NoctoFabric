package com.noctolisium.noctofabric.api.skill;

/**
 * Модификатор характеристики, который даёт узел классовой ветки за каждый ранг.
 */
public record StatModifier(
        String statKey,
        Operation operation,
        double valuePerRank
) {
    public enum Operation {
        FLAT,
        PERCENT_ADD,
        PERCENT_MULT
    }
}
