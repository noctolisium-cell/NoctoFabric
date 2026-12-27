package com.noctolisium.noctofabric.api.config;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Конфигурация Entity Activation Range (EAR) — адаптивного замедления AI далёких мобов
 * на больших RPG-картах (подход Paper/DAB) с полным иммунитетом для боссов и NPC.
 */
public final class NoctoEntityActivationConfig {
    private static volatile boolean enabled = true;
    private static volatile double monsterRange = 32.0;
    private static volatile double animalRange = 20.0;
    private static volatile double miscRange = 16.0;
    private static volatile int inactiveTickInterval = 10;
    private static volatile float bossHpImmunityThreshold = 100.0f;
    private static final Set<String> IMMUNE_ENTITY_IDS = ConcurrentHashMap.newKeySet();

    private NoctoEntityActivationConfig() {}

    public static boolean isEnabled() { return enabled; }
    public static void setEnabled(boolean v) { enabled = v; }

    public static double monsterRange() { return monsterRange; }
    public static void setMonsterRange(double blocks) { monsterRange = Math.max(8.0, blocks); }

    public static double animalRange() { return animalRange; }
    public static void setAnimalRange(double blocks) { animalRange = Math.max(8.0, blocks); }

    public static double miscRange() { return miscRange; }
    public static void setMiscRange(double blocks) { miscRange = Math.max(8.0, blocks); }

    public static int inactiveTickInterval() { return inactiveTickInterval; }
    public static void setInactiveTickInterval(int ticks) { inactiveTickInterval = Math.clamp(ticks, 2, 40); }

    public static float bossHpImmunityThreshold() { return bossHpImmunityThreshold; }
    public static void setBossHpImmunityThreshold(float hp) { bossHpImmunityThreshold = Math.max(20.0f, hp); }

    public static void addImmuneEntity(String entityId) {
        if (entityId != null && !entityId.isBlank()) {
            IMMUNE_ENTITY_IDS.add(entityId.trim().toLowerCase());
        }
    }

    public static boolean isImmuneEntity(String entityId) {
        return entityId != null && IMMUNE_ENTITY_IDS.contains(entityId.toLowerCase());
    }
}
