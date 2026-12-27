package com.noctolisium.noctofabric.api.combat;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

/**
 * Один слой щита на сущности в многослойной системе NoctoDefenseEngine.
 * Щиты расходуются строго по убыванию priority; при равном приоритете первым тратится щит с меньшим оставшимся временем.
 */
public final class ShieldLayer {
    private final String layerId;
    private final double maxAmount;
    private double amount;
    private final int priority;
    private int remainingTicks; // -1 = бессрочный до разрушения
    private final NoctoDamageType absorbedType; // null = универсальный щит
    private final boolean absorbsTrueDamage;

    public ShieldLayer(
            String layerId,
            double amount,
            int durationTicks,
            int priority,
            NoctoDamageType absorbedType,
            boolean absorbsTrueDamage
    ) {
        this.layerId = layerId;
        this.maxAmount = Math.max(0.0, amount);
        this.amount = this.maxAmount;
        this.remainingTicks = durationTicks;
        this.priority = priority;
        this.absorbedType = absorbedType;
        this.absorbsTrueDamage = absorbsTrueDamage;
    }

    public String layerId() {
        return layerId;
    }

    public double amount() {
        return amount;
    }

    public double maxAmount() {
        return maxAmount;
    }

    public int priority() {
        return priority;
    }

    public int remainingTicks() {
        return remainingTicks;
    }

    public boolean isPermanent() {
        return remainingTicks < 0;
    }

    public NoctoDamageType absorbedType() {
        return absorbedType;
    }

    public boolean absorbsTrueDamage() {
        return absorbsTrueDamage;
    }

    public boolean canAbsorb(NoctoDamageType damageType) {
        if (amount <= 0.0 || damageType == null) {
            return false;
        }
        if (damageType.ignoresAllResistances()) {
            return absorbsTrueDamage;
        }
        return absorbedType == null || absorbedType == damageType;
    }

    public double absorb(double incoming) {
        if (incoming <= 0.0 || amount <= 0.0) {
            return 0.0;
        }
        double absorbed = Math.min(amount, incoming);
        amount -= absorbed;
        return absorbed;
    }

    /**
     * Тикает таймер щита. Возвращает true, если время истекло.
     */
    public boolean tickAndCheckExpired() {
        if (remainingTicks < 0) {
            return false;
        }
        return --remainingTicks <= 0;
    }

    public boolean isDepleted() {
        return amount <= 1e-6;
    }

    /**
     * Ключ сортировки оставшегося времени (бессрочные щиты расходуются последними при равном приоритете).
     */
    public int sortTicks() {
        return remainingTicks < 0 ? Integer.MAX_VALUE : remainingTicks;
    }
}
