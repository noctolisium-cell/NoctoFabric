package com.noctolisium.noctofabric.api.client;

import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.DefenseStateSyncedEvent;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.LocalStatsSyncedEvent;
import com.noctolisium.noctofabric.api.event.ClientSyncEvents.ReactionStateSyncedEvent;

import com.noctolisium.noctofabric.api.party.PartyState;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Потокобезопасный клиентский кэш синхронизированных данных ядра (статы игрока, реакции Endfield, щиты, Stagger и отряд из 4 героев).
 * Любой UI/HUD-мод может читать актуальные статы, щиты, полоску Stagger, отряд и иконки статусов в 1 строку.
 */
public final class NoctoClientState {
    private static volatile LocalStatsSyncedEvent localStats = new LocalStatsSyncedEvent(
            DefenseMode.VANILLA_BRIDGE,
            0.0f, 10.0f, 0.05f, 1.5f, 0.0f, 0.0f,
            new float[6]
    );
    private static volatile PartyState localParty = new PartyState();
    private static final Map<Integer, ReactionStateSyncedEvent> ENTITY_REACTIONS = new ConcurrentHashMap<>();
    private static final Map<Integer, DefenseStateSyncedEvent> ENTITY_DEFENSE = new ConcurrentHashMap<>();
    private static volatile long fastTeleportBypassUntilMs = 0L;

    private NoctoClientState() {}

    public static void markFastTeleportWindow(int durationMs) {
        fastTeleportBypassUntilMs = System.currentTimeMillis() + Math.max(250, durationMs);
    }

    public static boolean isFastTeleportActive() {
        return System.currentTimeMillis() <= fastTeleportBypassUntilMs;
    }

    public static void consumeFastTeleportWindow() {
        fastTeleportBypassUntilMs = 0L;
    }

    public static LocalStatsSyncedEvent getLocalStats() {
        return localStats;
    }

    public static PartyState getLocalParty() {
        return localParty;
    }

    public static void updateLocalParty(PartyState party) {
        if (party != null) {
            localParty = party;
        }
    }

    public static ReactionStateSyncedEvent getEntityReactions(int entityId) {
        return ENTITY_REACTIONS.get(entityId);
    }

    public static DefenseStateSyncedEvent getEntityDefense(int entityId) {
        return ENTITY_DEFENSE.get(entityId);
    }

    public static void updateLocalStats(LocalStatsSyncedEvent snapshot) {
        if (snapshot != null) {
            localStats = snapshot;
        }
    }

    public static void updateEntityReactions(ReactionStateSyncedEvent snapshot) {
        if (snapshot == null) {
            return;
        }
        if (snapshot.isEmpty()) {
            ENTITY_REACTIONS.remove(snapshot.entityId());
        } else {
            ENTITY_REACTIONS.put(snapshot.entityId(), snapshot);
        }
    }

    public static void updateEntityDefense(DefenseStateSyncedEvent snapshot) {
        if (snapshot == null) {
            return;
        }
        if (snapshot.isEmpty()) {
            ENTITY_DEFENSE.remove(snapshot.entityId());
        } else {
            ENTITY_DEFENSE.put(snapshot.entityId(), snapshot);
        }
    }

    private static final Map<String, String> WORLD_STATES = new ConcurrentHashMap<>();
    private static final Map<String, String> PLAYER_STATES = new ConcurrentHashMap<>();
    private static final Map<String, String> INSTANCE_STATES = new ConcurrentHashMap<>();
    private static final Map<String, Map<String, String>> ENTITY_STATES = new ConcurrentHashMap<>();
    private static volatile String activeEnvironmentTag = "default";

    public static String getWorldState(String key) {
        return WORLD_STATES.get(key);
    }

    public static String getPlayerState(String key) {
        return PLAYER_STATES.get(key);
    }

    public static String getInstanceState(String key) {
        return INSTANCE_STATES.get(key);
    }

    public static String getEntityState(String entityOwnerId, String key) {
        Map<String, String> m = ENTITY_STATES.get(entityOwnerId);
        return m == null ? null : m.get(key);
    }

    public static String getActiveEnvironmentTag() {
        return activeEnvironmentTag;
    }

    public static void updateSyncedState(com.noctolisium.noctofabric.api.state.StateScope scope, String ownerId, String key, String value) {
        if (scope == null || key == null) {
            return;
        }
        if ("__env_tag".equals(key)) {
            activeEnvironmentTag = (value == null || value.isBlank()) ? "default" : value;
            return;
        }
        Map<String, String> target = switch (scope) {
            case WORLD -> WORLD_STATES;
            case PLAYER -> PLAYER_STATES;
            case INSTANCE -> INSTANCE_STATES;
            case ENTITY -> ENTITY_STATES.computeIfAbsent(ownerId == null ? "" : ownerId, _ -> new ConcurrentHashMap<>());
        };
        if (value == null) {
            target.remove(key);
        } else {
            target.put(key, value);
        }
    }

    public static void clearEntityCachesOnly() {
        ENTITY_REACTIONS.clear();
        ENTITY_DEFENSE.clear();
        ENTITY_STATES.clear();
    }

    public static void clearAll() {
        ENTITY_REACTIONS.clear();
        ENTITY_DEFENSE.clear();
        WORLD_STATES.clear();
        PLAYER_STATES.clear();
        INSTANCE_STATES.clear();
        ENTITY_STATES.clear();
        activeEnvironmentTag = "default";
        fastTeleportBypassUntilMs = 0L;
        localParty = new PartyState();
        localStats = new LocalStatsSyncedEvent(
                DefenseMode.VANILLA_BRIDGE,
                0.0f, 10.0f, 0.05f, 1.5f, 0.0f, 0.0f,
                new float[6]
        );
    }
}
