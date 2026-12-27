package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.UUID;

/**
 * Компактное состояние активных статусов и реакций Endfield на одной сущности.
 * Хранится в памяти сервера и автоматически очищается при истечении всех таймеров или смерти цели.
 */
public final class EntityReactionState {
    // Активный Arts Infliction (до 4 стаков одной стихии)
    public NoctoDamageType activeArtsElement = null;
    public int artsStacks = 0;
    public int artsTicksLeft = 0;

    // Физический статус Vulnerable (до 4 стаков)
    public int vulnerableStacks = 0;
    public int vulnerableTicksLeft = 0;

    // Combustion (Heat DoT)
    public int combustionTicksLeft = 0;
    public int combustionTickCounter = 0;
    public double combustionTickDamage = 0.0;
    public UUID combustionAttackerUuid = null;

    // Electrification (+входящий Arts-урон)
    public int electrificationTicksLeft = 0;
    public double electrificationArtsBonusPct = 0.0;

    // Solidification (заморозка + окно под Shatter)
    public int solidificationTicksLeft = 0;

    // Corrosion (нарастающее снижение всех резистов)
    public int corrosionTicksLeft = 0;
    public int corrosionTotalDuration = 0;
    public double corrosionMaxResShred = 0.0;

    // Breach (+входящий Physical-урон)
    public int breachTicksLeft = 0;
    public double breachPhysicalBonusPct = 0.0;

    public boolean isEmpty() {
        return artsTicksLeft <= 0
                && vulnerableTicksLeft <= 0
                && combustionTicksLeft <= 0
                && electrificationTicksLeft <= 0
                && solidificationTicksLeft <= 0
                && corrosionTicksLeft <= 0
                && breachTicksLeft <= 0;
    }

    /**
     * Текущее снижение всех резистов от Corrosion (нарастает от 40% до 100% от макс. значения по мере действия).
     */
    public double currentCorrosionResShred() {
        if (corrosionTicksLeft <= 0 || corrosionTotalDuration <= 0) {
            return 0.0;
        }
        double elapsedRatio = 1.0 - ((double) corrosionTicksLeft / (double) corrosionTotalDuration);
        double ramp = 0.4 + 0.6 * Math.clamp(elapsedRatio, 0.0, 1.0);
        return corrosionMaxResShred * ramp;
    }
}
