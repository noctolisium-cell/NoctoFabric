package com.noctolisium.noctofabric.api.party;

import java.util.Arrays;
import java.util.List;

/**
 * Снимок отряда игрока из 4 героев (слоты 0..3) с указанием активного героя и глобального КД свапа.
 */
public final class PartyState {
    public static final int MAX_SLOTS = 4;

    private final HeroSlotData[] slots = new HeroSlotData[MAX_SLOTS];
    private int activeSlotIndex = 0;
    private int globalSwapCooldownTicks = 0;

    public PartyState() {
        for (int i = 0; i < MAX_SLOTS; i++) {
            slots[i] = HeroSlotData.empty(i);
        }
    }

    public HeroSlotData getSlot(int index) {
        if (index < 0 || index >= MAX_SLOTS) {
            return HeroSlotData.empty(0);
        }
        return slots[index];
    }

    public void setSlot(int index, HeroSlotData data) {
        if (index >= 0 && index < MAX_SLOTS) {
            slots[index] = data != null ? data : HeroSlotData.empty(index);
        }
    }

    public List<HeroSlotData> allSlots() {
        return List.of(Arrays.copyOf(slots, MAX_SLOTS));
    }

    public int activeSlotIndex() {
        return activeSlotIndex;
    }

    public void setActiveSlotIndex(int index) {
        if (index >= 0 && index < MAX_SLOTS) {
            this.activeSlotIndex = index;
        }
    }

    public HeroSlotData activeHero() {
        return slots[activeSlotIndex];
    }

    public int globalSwapCooldownTicks() {
        return globalSwapCooldownTicks;
    }

    public void setGlobalSwapCooldownTicks(int ticks) {
        this.globalSwapCooldownTicks = Math.max(0, ticks);
    }
}
