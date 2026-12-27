package com.noctolisium.noctofabric.api.render;

/**
 * Режим встроенного динамического освещения NoctoFabric (по умолчанию FANCY).
 */
public enum DynamicLightMode {
    OFF("Выкл", 0),
    FAST("Быстро", 2),
    FANCY("Плавно", 1),
    REALTIME("Реалтайм", 1);

    private final String displayName;
    private final int updateIntervalTicks;

    DynamicLightMode(String displayName, int updateIntervalTicks) {
        this.displayName = displayName;
        this.updateIntervalTicks = updateIntervalTicks;
    }

    public String displayName() {
        return displayName;
    }

    public int updateIntervalTicks() {
        return updateIntervalTicks;
    }

    public boolean isEnabled() {
        return this != OFF;
    }

    public DynamicLightMode next() {
        DynamicLightMode[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }
}
