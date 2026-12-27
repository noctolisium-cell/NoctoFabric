package com.noctolisium.noctofabric.api.skill;

import java.util.List;

/**
 * Узел индивидуальной классовой ветки прокачки игрока.
 */
public record SkillNode(
        String nodeId,
        String classId,
        String displayName,
        NodeKind kind,
        int maxRank,
        int pointCostPerRank,
        List<String> prerequisiteNodeIds,
        List<String> mutuallyExclusiveNodeIds,
        List<StatModifier> modifiers
) {
    public enum NodeKind {
        ACTIVE_SKILL,
        PASSIVE_STAT,
        SKILL_MODIFIER,
        ULTIMATE
    }
}
