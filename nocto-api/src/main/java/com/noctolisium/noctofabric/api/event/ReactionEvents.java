package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.combat.CombatReactionType;
import com.noctolisium.noctofabric.api.combat.PhysicalStatusKind;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.UUID;

/**
 * События ядрового движка статусов и реакций для NoctoEventBus.CORE.
 * Контент-моды могут подписываться на них для VFX, звуков, пассивок и UI-иконок.
 */
public final class ReactionEvents {
    private ReactionEvents() {}

    public record ArtsInflictionAppliedEvent(
            UUID attackerUuid,
            UUID victimUuid,
            NoctoDamageType element,
            int currentStacks
    ) {}

    public record CombatReactionTriggeredEvent(
            UUID attackerUuid,
            UUID victimUuid,
            CombatReactionType reaction,
            int consumedStacks,
            double bonusDamage
    ) {}

    public record PhysicalStatusTriggeredEvent(
            UUID attackerUuid,
            UUID victimUuid,
            PhysicalStatusKind status,
            int stacksUsed,
            double bonusDamage
    ) {}
}
