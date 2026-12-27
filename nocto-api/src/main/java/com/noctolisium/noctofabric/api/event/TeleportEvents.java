package com.noctolisium.noctofabric.api.event;

import java.util.UUID;

/**
 * События межпространственного телепорта NoctoFastTeleport.
 * Публикуются на NoctoEventBus.CORE, чтобы контент-моды могли отменять или перехватывать переходы.
 */
public final class TeleportEvents {
    private TeleportEvents() {}

    public static final class PreCrossDimensionTeleportEvent {
        private final UUID playerUuid;
        private final String fromDimensionId;
        private final String toDimensionId;
        private final double targetX;
        private final double targetY;
        private final double targetZ;
        private boolean cancelled = false;

        public PreCrossDimensionTeleportEvent(
                UUID playerUuid,
                String fromDimensionId,
                String toDimensionId,
                double targetX,
                double targetY,
                double targetZ
        ) {
            this.playerUuid = playerUuid;
            this.fromDimensionId = fromDimensionId;
            this.toDimensionId = toDimensionId;
            this.targetX = targetX;
            this.targetY = targetY;
            this.targetZ = targetZ;
        }

        public UUID playerUuid() { return playerUuid; }
        public String fromDimensionId() { return fromDimensionId; }
        public String toDimensionId() { return toDimensionId; }
        public double targetX() { return targetX; }
        public double targetY() { return targetY; }
        public double targetZ() { return targetZ; }
        public boolean isCancelled() { return cancelled; }
        public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    }

    public record PostCrossDimensionTeleportEvent(
            UUID playerUuid,
            String fromDimensionId,
            String toDimensionId,
            double x,
            double y,
            double z,
            long elapsedMillis
    ) {}
}
