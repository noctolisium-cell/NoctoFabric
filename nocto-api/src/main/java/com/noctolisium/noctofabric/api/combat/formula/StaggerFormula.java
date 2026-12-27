package com.noctolisium.noctofabric.api.combat.formula;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

/**
 * Подключаемая стратегия расчёта полоски Stagger (пробой стойки / оглушение).
 * Дефолтная реализация соответствует модели Arknights: Endfield (1.30x урон в пробое, 100 тиков оглушения).
 */
public interface StaggerFormula {

    default double computeStaggerGain(double rawStagger, double currentStagger, double maxStagger, boolean isStaggered) {
        return isStaggered ? 0.0 : Math.max(0.0, rawStagger);
    }

    default double computeVulnerabilityMultiplier(NoctoDamageType damageType) {
        return 1.30;
    }

    default int computeBreakDurationTicks(double maxStagger) {
        return 100; // 5 секунд
    }

    StaggerFormula DEFAULT_ENDFIELD = new StaggerFormula() {};
}
