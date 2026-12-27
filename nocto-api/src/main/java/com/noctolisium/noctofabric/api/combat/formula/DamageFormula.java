package com.noctolisium.noctofabric.api.combat.formula;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

/**
 * Подключаемая стратегия расчёта итогового урона (Strategy SPI).
 * По умолчанию NoctoFabric использует сверхбыстрый Rust FFM конвейер Endfield;
 * контент-мод может подменить формулу в 1 строку через NoctoCombatFormulas.setDamageFormula(...).
 */
@FunctionalInterface
public interface DamageFormula {

    record DamageInput(
            double rawAmount,
            NoctoDamageType damageType,
            double effectiveDefense,
            double totalResistance,
            double armorPenPct,
            double flatPen,
            double critChance,
            double critMultiplier,
            double shieldAmount,
            double reactionMultiplier,
            double staggerMultiplier
    ) {}

    record DamageResult(
            double finalHpDamage,
            double shieldAbsorbed,
            double remainingShield,
            boolean crit
    ) {}

    DamageResult compute(DamageInput input);
}
