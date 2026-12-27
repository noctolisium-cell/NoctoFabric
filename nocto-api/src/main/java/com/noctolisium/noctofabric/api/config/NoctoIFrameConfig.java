package com.noctolisium.noctofabric.api.config;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.EnumMap;
import java.util.Map;

/**
 * Ядровая конфигурация кадров неуязвимости (i-frames / invulnerableTime) по типу урона.
 * По умолчанию убирает ванильную проблему «съедания» быстрых комбо, DoT-тиков и Arts Burst
 * 10-тиковой неуязвимостью Minecraft.
 *
 * Пример для контент-модов:
 *   NoctoIFrameConfig.setTicks(NoctoDamageType.HEAT, 0);
 */
public final class NoctoIFrameConfig {
    private static volatile boolean enabled = true;
    private static final Map<NoctoDamageType, Integer> TICKS_BY_TYPE = new EnumMap<>(NoctoDamageType.class);

    static {
        // Значения в тиках invulnerableTime (ваниль использует 20, из которых 10 — полная неуязвимость)
        TICKS_BY_TYPE.put(NoctoDamageType.PHYSICAL, 10);
        TICKS_BY_TYPE.put(NoctoDamageType.HEAT, 4);
        TICKS_BY_TYPE.put(NoctoDamageType.ELECTRIC, 4);
        TICKS_BY_TYPE.put(NoctoDamageType.CRYO, 6);
        TICKS_BY_TYPE.put(NoctoDamageType.NATURE, 4);
        TICKS_BY_TYPE.put(NoctoDamageType.AETHER, 4);
        TICKS_BY_TYPE.put(NoctoDamageType.TRUE_DAMAGE, 0);
    }

    private NoctoIFrameConfig() {}

    public static void setEnabled(boolean value) {
        enabled = value;
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static synchronized void setTicks(NoctoDamageType type, int ticks) {
        if (type != null) {
            TICKS_BY_TYPE.put(type, Math.clamp(ticks, 0, 40));
        }
    }

    public static synchronized int getTicks(NoctoDamageType type) {
        if (type == null) {
            return 10;
        }
        return TICKS_BY_TYPE.getOrDefault(type, 10);
    }

    /**
     * Если для данного типа урона i-frames заданы в 0, удар не должен блокироваться предыдущими i-frames.
     */
    public static boolean bypassesExistingIFrames(NoctoDamageType type) {
        return enabled && getTicks(type) == 0;
    }
}
