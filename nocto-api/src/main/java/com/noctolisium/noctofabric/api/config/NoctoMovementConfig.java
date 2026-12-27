package com.noctolisium.noctofabric.api.config;

/**
 * Конфигурация умного анти-кика сервера ("moved too quickly" и "Flying is not enabled")
 * для RPG-рывков, крюков, предметов с полётом/глайдером, высокой скорости и NoctoFastTeleport.
 */
public final class NoctoMovementConfig {
    private static volatile boolean smartAntiKickEnabled = true;
    private static volatile boolean smartFlightAntiKickEnabled = true;
    private static volatile boolean scanInventoryForFlightItems = true;
    private static volatile boolean globalBypassEnabled = false;
    private static volatile double highSpeedBypassThreshold = 0.15; // ванильная база игрока = 0.10
    private static volatile int teleportGraceTicks = 40;            // 2 сек после телепорта
    private static volatile int defaultDashGraceTicks = 25;         // 1.25 сек после рывка/блинка

    private NoctoMovementConfig() {}

    public static void setSmartAntiKickEnabled(boolean enabled) {
        smartAntiKickEnabled = enabled;
    }

    public static void setSmartFlightAntiKickEnabled(boolean enabled) {
        smartFlightAntiKickEnabled = enabled;
    }

    public static void setScanInventoryForFlightItems(boolean scanInventory) {
        scanInventoryForFlightItems = scanInventory;
    }

    public static void setGlobalBypassEnabled(boolean bypass) {
        globalBypassEnabled = bypass;
    }

    public static void setHighSpeedBypassThreshold(double threshold) {
        highSpeedBypassThreshold = Math.clamp(threshold, 0.10, 10.0);
    }

    public static void setTeleportGraceTicks(int ticks) {
        teleportGraceTicks = Math.clamp(ticks, 0, 200);
    }

    public static void setDefaultDashGraceTicks(int ticks) {
        defaultDashGraceTicks = Math.clamp(ticks, 0, 200);
    }

    public static boolean isSmartAntiKickEnabled() {
        return smartAntiKickEnabled;
    }

    public static boolean isSmartFlightAntiKickEnabled() {
        return smartFlightAntiKickEnabled;
    }

    public static boolean isScanInventoryForFlightItems() {
        return scanInventoryForFlightItems;
    }

    public static boolean isGlobalBypassEnabled() {
        return globalBypassEnabled;
    }

    public static double highSpeedBypassThreshold() {
        return highSpeedBypassThreshold;
    }

    public static int teleportGraceTicks() {
        return teleportGraceTicks;
    }

    public static int defaultDashGraceTicks() {
        return defaultDashGraceTicks;
    }
}
