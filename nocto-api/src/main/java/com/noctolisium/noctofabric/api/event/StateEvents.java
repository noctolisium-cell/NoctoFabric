package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.state.StateScope;

/**
 * События движка состояний NoctoStateEngine, публикуемые в NoctoEventBus.CORE.
 * Контент-моды подписываются на них для смены фаз боссов, сюжета, погоды, неба, музыки и HUD.
 */
public final class StateEvents {
    private StateEvents() {}

    /**
     * Публикуется на сервере после валидного изменения любого стейта.
     * ownerId: "global" для WORLD, instanceId для INSTANCE, UUID строкой для PLAYER/ENTITY.
     */
    public record StateChangedEvent(
            StateScope scope,
            String ownerId,
            String key,
            String oldValue,
            String newValue,
            String sourceRuleId
    ) {}

    /**
     * Публикуется при смене активного тега окружения (например, "eclipse", "boss_phase_2", "default").
     */
    public record EnvironmentTagChangedEvent(
            String dimensionOrInstanceId,
            String oldTag,
            String newTag
    ) {}

    /**
     * Пользовательский сюжетный/боевой триггер, выпущенный правилом StateTriggerRule.
     */
    public record CustomTriggerEvent(
            String eventId,
            String ruleId,
            StateScope triggerScope,
            String ownerId
    ) {}

    /**
     * Публикуется на клиенте при получении дельта-обновления стейта с сервера.
     */
    public record ClientStateSyncedEvent(
            StateScope scope,
            String ownerId,
            String key,
            String value
    ) {}
}
