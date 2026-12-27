package com.noctolisium.noctofabric.api.state;

import java.util.Locale;

/**
 * Область видимости состояния в NoctoStateEngine:
 * - WORLD    — глобальное состояние мира/сервера (сохраняется на диск, синхронизируется всем игрокам);
 * - INSTANCE — временное состояние инстанса/арены босса (в памяти, очищается при закрытии инстанса);
 * - PLAYER   — сюжетный/прогрессионный стейт конкретного игрока (сохраняется на диск, синхронизируется игроку);
 * - ENTITY   — динамический стейт сущности/фазы босса (в памяти, очищается при смерти/выгрузке).
 */
public enum StateScope {
    WORLD("world", true),
    INSTANCE("instance", false),
    PLAYER("player", true),
    ENTITY("entity", false);

    private final String id;
    private final boolean persistent;

    StateScope(String id, boolean persistent) {
        this.id = id;
        this.persistent = persistent;
    }

    public String id() {
        return id;
    }

    public boolean isPersistent() {
        return persistent;
    }

    public static StateScope fromId(String raw) {
        if (raw == null || raw.isBlank()) {
            return WORLD;
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "world", "global" -> WORLD;
            case "instance", "arena", "dim" -> INSTANCE;
            case "player" -> PLAYER;
            case "entity", "boss" -> ENTITY;
            default -> WORLD;
        };
    }
}
