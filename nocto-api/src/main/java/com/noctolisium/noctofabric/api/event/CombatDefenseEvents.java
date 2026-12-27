package com.noctolisium.noctofabric.api.event;

import java.util.UUID;

/**
 * Ядровые события многослойных щитов и полоски Stagger (пробой стойки по модели Endfield).
 * Публикуются на NoctoEventBus.CORE.
 */
public final class CombatDefenseEvents {
    private CombatDefenseEvents() {}

    public record ShieldAppliedEvent(
            UUID entityUuid,
            String layerId,
            double amount,
            int durationTicks,
            int priority
    ) {}

    public record ShieldBrokenEvent(
            UUID entityUuid,
            UUID attackerUuid,
            String layerId,
            boolean expiredByTimer
    ) {}

    /**
     * Срабатывает при заполнении полоски Stagger до 100% (пробой стойки / окно для Finisher).
     */
    public record StaggerBrokenEvent(
            UUID entityUuid,
            UUID attackerUuid,
            double maxStagger,
            int stunDurationTicks,
            double damageMultiplier
    ) {}

    public record StaggerRecoveredEvent(
            UUID entityUuid
    ) {}
}
