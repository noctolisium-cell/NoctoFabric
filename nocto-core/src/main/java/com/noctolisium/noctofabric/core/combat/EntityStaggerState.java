package com.noctolisium.noctofabric.core.combat;

/**
 * Серверное состояние полоски Stagger (оглушение / пробой стойки по модели Arknights: Endfield).
 * Накопление до maxStagger переводит цель в состояние Staggered (оглушение + множитель входящего урона).
 */
public final class EntityStaggerState {
    public static final double DEFAULT_MAX_STAGGER = 100.0;
    public static final int DEFAULT_STUN_TICKS = 100;             // 5 секунд
    public static final double DEFAULT_DAMAGE_MULTIPLIER = 1.30;  // +30% входящего урона в пробое стойки
    public static final int DEFAULT_DECAY_DELAY_TICKS = 100;      // 5 секунд без получения stagger-урона
    public static final double DEFAULT_DECAY_PER_TICK = 0.4;      // 8 ед/сек после задержки

    public double maxStagger = DEFAULT_MAX_STAGGER;
    public double currentStagger = 0.0;
    public int stunDurationTicks = DEFAULT_STUN_TICKS;
    public double staggeredDamageMultiplier = DEFAULT_DAMAGE_MULTIPLIER;

    public int staggeredTicksLeft = 0;
    public int ticksSinceLastHit = 0;
    public int decayDelayTicks = DEFAULT_DECAY_DELAY_TICKS;
    public double decayPerTick = DEFAULT_DECAY_PER_TICK;

    public boolean isStaggered() {
        return staggeredTicksLeft > 0;
    }

    public boolean isEmpty() {
        return currentStagger <= 1e-6 && staggeredTicksLeft <= 0;
    }
}
