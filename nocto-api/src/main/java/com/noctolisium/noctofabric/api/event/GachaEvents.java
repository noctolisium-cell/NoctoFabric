package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.gacha.GachaRollResult;

import java.util.List;
import java.util.UUID;

/**
 * События серверного движка гачи для NoctoEventBus.CORE.
 */
public final class GachaEvents {
    private GachaEvents() {}

    /**
     * Вызывается ДО выполнения крутки.
     * Позволяет модулю экономики проверить и списать валюту или отменить крутку.
     */
    public static final class PreGachaRollEvent {
        private final UUID playerUuid;
        private final String bannerId;
        private final int rollCount;
        private boolean cancelled = false;
        private String cancelReason = "";

        public PreGachaRollEvent(UUID playerUuid, String bannerId, int rollCount) {
            this.playerUuid = playerUuid;
            this.bannerId = bannerId;
            this.rollCount = rollCount;
        }

        public UUID playerUuid() {
            return playerUuid;
        }

        public String bannerId() {
            return bannerId;
        }

        public int rollCount() {
            return rollCount;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public String cancelReason() {
            return cancelReason;
        }

        public void cancel(String reason) {
            this.cancelled = true;
            this.cancelReason = reason == null ? "" : reason;
        }
    }

    /**
     * Вызывается ПОСЛЕ завершения серии круток и сохранения нового гаранта в БД.
     * Используется для выдачи персонажей/оружия/дубликатов и запуска клиентской анимации.
     */
    public record PostGachaRollEvent(
            UUID playerUuid,
            String bannerId,
            List<GachaRollResult> results
    ) {}
}
