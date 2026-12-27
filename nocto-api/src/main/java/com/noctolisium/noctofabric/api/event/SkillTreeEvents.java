package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.skill.ComputedStatProfile;

import java.util.UUID;

/**
 * События системы классовых веток прокачки для NoctoEventBus.CORE.
 */
public final class SkillTreeEvents {
    private SkillTreeEvents() {}

    public record SkillNodeUnlockedEvent(
            UUID playerUuid,
            String classId,
            String nodeId,
            int oldRank,
            int newRank,
            int remainingPoints
    ) {}

    public record SkillTreeResetEvent(
            UUID playerUuid,
            String classId,
            int refundedPoints,
            int totalPointsAfterReset
    ) {}

    public record StatProfileRecalculatedEvent(
            UUID playerUuid,
            String classId,
            ComputedStatProfile profile
    ) {}
}
