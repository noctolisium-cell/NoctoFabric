package com.noctolisium.noctofabric.core.foundation;

import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Централизованный менеджер кулдаунов (способностей, предметов, реакций) на сервере:
 * опирается на счётчик тиков NoctoScheduler, не требует ручного декремента каждый тик
 * и автоматически очищается при выходе игрока или выгрузке сущности.
 */
public final class NoctoCooldowns {
    private static final Map<UUID, Map<String, Long>> EXPIRATIONS = new ConcurrentHashMap<>();

    private NoctoCooldowns() {}

    public static void start(UUID ownerUuid, String cooldownKey, int durationTicks) {
        if (ownerUuid == null || cooldownKey == null || cooldownKey.isBlank() || durationTicks <= 0) {
            return;
        }
        long expiresAt = NoctoScheduler.currentServerTick() + durationTicks;
        EXPIRATIONS.computeIfAbsent(ownerUuid, k -> new ConcurrentHashMap<>()).put(cooldownKey, expiresAt);
    }

    public static boolean isOnCooldown(UUID ownerUuid, String cooldownKey) {
        return remainingTicks(ownerUuid, cooldownKey) > 0;
    }

    public static int remainingTicks(UUID ownerUuid, String cooldownKey) {
        if (ownerUuid == null || cooldownKey == null) {
            return 0;
        }
        Map<String, Long> map = EXPIRATIONS.get(ownerUuid);
        if (map == null) {
            return 0;
        }
        Long expires = map.get(cooldownKey);
        if (expires == null) {
            return 0;
        }
        long rem = expires - NoctoScheduler.currentServerTick();
        if (rem <= 0) {
            map.remove(cooldownKey);
            return 0;
        }
        return (int) Math.min(Integer.MAX_VALUE, rem);
    }

    public static void clear(UUID ownerUuid, String cooldownKey) {
        if (ownerUuid == null || cooldownKey == null) {
            return;
        }
        Map<String, Long> map = EXPIRATIONS.get(ownerUuid);
        if (map != null) {
            map.remove(cooldownKey);
        }
    }

    public static void clearOwner(UUID ownerUuid) {
        if (ownerUuid != null) {
            EXPIRATIONS.remove(ownerUuid);
        }
    }

    public static Map<String, Long> rawOwnerMap(UUID ownerUuid) {
        Map<String, Long> map = ownerUuid == null ? null : EXPIRATIONS.get(ownerUuid);
        return map == null ? Map.of() : Collections.unmodifiableMap(map);
    }

    public static void clearAll() {
        EXPIRATIONS.clear();
    }
}
