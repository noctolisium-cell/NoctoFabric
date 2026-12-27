package com.noctolisium.noctofabric.api.party;

/**
 * Состояние одного слота героя в отряде игрока (всего 4 слота: индексы 0..3).
 * Конкретные модели, оружие и скиллы героев задаются контент-модами по heroId и classId.
 */
public record HeroSlotData(
        int slotIndex,
        String heroId,
        String displayName,
        String classId,
        float currentHp,
        float maxHp,
        float energy,
        float maxEnergy,
        int swapCooldownTicks,
        boolean alive
) {
    public static HeroSlotData empty(int slotIndex) {
        return new HeroSlotData(slotIndex, "", "", "", 0f, 0f, 0f, 100f, 0, false);
    }

    public boolean isEmpty() {
        return heroId == null || heroId.isBlank();
    }

    public HeroSlotData withHp(float newHp) {
        float clamped = Math.clamp(newHp, 0f, Math.max(1f, maxHp));
        return new HeroSlotData(slotIndex, heroId, displayName, classId, clamped, maxHp, energy, maxEnergy, swapCooldownTicks, clamped > 0f);
    }

    public HeroSlotData withCooldown(int newCooldownTicks) {
        return new HeroSlotData(slotIndex, heroId, displayName, classId, currentHp, maxHp, energy, maxEnergy, Math.max(0, newCooldownTicks), alive);
    }

    public HeroSlotData withSlotIndex(int newSlotIndex) {
        return new HeroSlotData(newSlotIndex, heroId, displayName, classId, currentHp, maxHp, energy, maxEnergy, swapCooldownTicks, alive);
    }
}
