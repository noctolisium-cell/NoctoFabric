package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.world.ZoneDefinition;

import java.util.UUID;

/**
 * События входа и выхода игрока/сущности из пространственных зон (NoctoZoneEngine).
 * Публикуются в NoctoEventBus.CORE.
 */
public final class ZoneEvents {
    private ZoneEvents() {}

    public record ZoneEnterEvent(
            UUID entityUuid,
            String dimensionId,
            ZoneDefinition zone
    ) {}

    public record ZoneLeaveEvent(
            UUID entityUuid,
            String dimensionId,
            ZoneDefinition zone
    ) {}
}
