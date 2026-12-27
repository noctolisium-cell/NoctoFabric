package com.noctolisium.noctofabric.api.damage;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Многокомпонентный пакет урона: один удар или скилл может нести несколько типов урона одновременно.
 */
public final class DamagePacket {
    public record Component(
            NoctoDamageType type,
            double rawAmount,
            double armorPenPct,
            double flatPen,
            double critChance,
            double critMultiplier
    ) {}

    private final List<Component> components = new ArrayList<>(4);
    private boolean ignoreIFrames = false;
    private int customIFrameTicks = 10;

    public DamagePacket add(NoctoDamageType type, double rawAmount) {
        return add(type, rawAmount, 0.0, 0.0, 0.05, 1.5);
    }

    public DamagePacket add(
            NoctoDamageType type,
            double rawAmount,
            double armorPenPct,
            double flatPen,
            double critChance,
            double critMultiplier
    ) {
        this.components.add(new Component(type, rawAmount, armorPenPct, flatPen, critChance, critMultiplier));
        return this;
    }

    public DamagePacket ignoreIFrames(boolean ignore) {
        this.ignoreIFrames = ignore;
        return this;
    }

    public DamagePacket customIFrameTicks(int ticks) {
        this.customIFrameTicks = Math.max(0, ticks);
        return this;
    }

    public List<Component> components() {
        return Collections.unmodifiableList(components);
    }

    public boolean ignoresIFrames() {
        return ignoreIFrames;
    }

    public int customIFrameTicks() {
        return customIFrameTicks;
    }
}
