package com.noctolisium.noctofabric.api.config;

/**
 * Конфигурация расширенной высоты мира Overworld в NoctoFabric (по умолчанию 1024 блока: Y = -64..959, 64 секции).
 * Требования движка Minecraft/Java: minY и height строго кратны 16, minY >= -2032, minY + height <= 2032.
 */
public final class NoctoWorldHeightConfig {
    public static final int DEFAULT_OVERWORLD_MIN_Y = -64;
    public static final int DEFAULT_OVERWORLD_HEIGHT = 1024;
    public static final int ABSOLUTE_MIN_Y = -2032;
    public static final int ABSOLUTE_MAX_Y_EXCLUSIVE = 2032;

    private static volatile boolean enabled = true;
    private static volatile int overworldMinY = DEFAULT_OVERWORLD_MIN_Y;
    private static volatile int overworldHeight = DEFAULT_OVERWORLD_HEIGHT;
    private static volatile boolean scaleLogicalHeight = true;

    private NoctoWorldHeightConfig() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static int overworldMinY() {
        return overworldMinY;
    }

    public static int overworldHeight() {
        return overworldHeight;
    }

    public static int overworldMaxYInclusive() {
        return overworldMinY + overworldHeight - 1;
    }

    public static boolean isScaleLogicalHeight() {
        return scaleLogicalHeight;
    }

    public static void setScaleLogicalHeight(boolean value) {
        scaleLogicalHeight = value;
    }

    /**
     * Задаёт minY и общую высоту Overworld с автоматическим выравниванием по кратности 16
     * и проверкой границ движка Minecraft (-2032 .. +2032).
     */
    public static void configureOverworld(int minY, int height) {
        int alignedMinY = alignDown16(Math.clamp(minY, ABSOLUTE_MIN_Y, 0));
        int maxAllowedHeight = alignDown16(ABSOLUTE_MAX_Y_EXCLUSIVE - alignedMinY);
        int alignedHeight = alignDown16(Math.clamp(height, 384, maxAllowedHeight));
        overworldMinY = alignedMinY;
        overworldHeight = alignedHeight;
    }

    private static int alignDown16(int value) {
        return Math.floorDiv(value, 16) * 16;
    }
}
