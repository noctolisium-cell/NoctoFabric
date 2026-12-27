package com.noctolisium.noctofabric.api.event;

/**
 * События жизненного цикла временных инстанс-измерений (рейды, арены боссов, данжи).
 * Публикуются на NoctoEventBus.CORE.
 */
public final class InstanceEvents {
    private InstanceEvents() {}

    public record InstanceCreatedEvent(String instanceId, String dimensionId) {}

    public record InstanceClosingEvent(String instanceId, String dimensionId, String reason) {}

    public record InstanceClosedEvent(String instanceId, String dimensionId) {}
}
