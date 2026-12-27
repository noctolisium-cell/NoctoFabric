package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

/**
 * Клиентские события синхронизации NoctoNetSync.
 * Контент-моды (HUD, всплывающие цифры урона, полоски щитов/Stagger, VFX-индикаторы реакций Endfield)
 * подписываются на них через @SubscribeEvent на NoctoEventBus.CORE без ручной работы с пакетами Fabric.
 */
public final class ClientSyncEvents {
    public static final int MASK_COMBUSTION = 1 << 0;
    public static final int MASK_ELECTRIFICATION = 1 << 1;
    public static final int MASK_SOLIDIFICATION = 1 << 2;
    public static final int MASK_CORROSION = 1 << 3;
    public static final int MASK_BREACH = 1 << 4;

    private ClientSyncEvents() {}

    /**
     * Приходит на клиент при нанесении урона сущности в радиусе видимости — готовые данные для всплывающих цифр.
     */
    public record DamageNumberReceivedEvent(
            int entityId,
            float x,
            float y,
            float z,
            NoctoDamageType damageType,
            float hpDamage,
            float shieldAbsorbed,
            boolean crit
    ) {}

    /**
     * Приходит на клиент только при изменении стаков/реакций Endfield на сущности (дельта-синхронизация).
     */
    public record ReactionStateSyncedEvent(
            int entityId,
            NoctoDamageType activeArtsElement,
            int artsStacks,
            int vulnerableStacks,
            int activeReactionMask
    ) {
        public boolean hasCombustion() {
            return (activeReactionMask & MASK_COMBUSTION) != 0;
        }

        public boolean hasElectrification() {
            return (activeReactionMask & MASK_ELECTRIFICATION) != 0;
        }

        public boolean hasSolidification() {
            return (activeReactionMask & MASK_SOLIDIFICATION) != 0;
        }

        public boolean hasCorrosion() {
            return (activeReactionMask & MASK_CORROSION) != 0;
        }

        public boolean hasBreach() {
            return (activeReactionMask & MASK_BREACH) != 0;
        }

        public boolean isEmpty() {
            return activeArtsElement == null && artsStacks <= 0 && vulnerableStacks <= 0 && activeReactionMask == 0;
        }
    }

    /**
     * Приходит на клиент после применения дельты боевых статов локального игрока (и режима брони DefenseMode).
     * Индексы resistances: 0=PHYSICAL, 1=HEAT, 2=ELECTRIC, 3=CRYO, 4=NATURE, 5=AETHER.
     */
    public record LocalStatsSyncedEvent(
            DefenseMode defenseMode,
            float defense,
            float atk,
            float critChance,
            float critMultiplier,
            float armorPenPct,
            float flatPen,
            float[] resistances
    ) {
        public float resistance(NoctoDamageType type) {
            if (type == null || type.ignoresAllResistances() || resistances == null || resistances.length < 6) {
                return 0.0f;
            }
            return switch (type) {
                case PHYSICAL -> resistances[0];
                case HEAT -> resistances[1];
                case ELECTRIC -> resistances[2];
                case CRYO -> resistances[3];
                case NATURE -> resistances[4];
                case AETHER -> resistances[5];
                case TRUE_DAMAGE -> 0.0f;
            };
        }
    }

    /**
     * Приходит на клиент при изменении суммарного многослойного щита или полоски Stagger сущности.
     */
    public record DefenseStateSyncedEvent(
            int entityId,
            float totalShield,
            float maxShield,
            float staggerCurrent,
            float staggerMax,
            boolean staggered,
            int staggerTicksLeft
    ) {
        public float shieldRatio() {
            return maxShield > 0.0f ? Math.clamp(totalShield / maxShield, 0.0f, 1.0f) : 0.0f;
        }

        public float staggerRatio() {
            return staggerMax > 0.0f ? Math.clamp(staggerCurrent / staggerMax, 0.0f, 1.0f) : 0.0f;
        }

        public boolean isEmpty() {
            return totalShield <= 0.0f && staggerCurrent <= 0.0f && !staggered;
        }
    }
}
