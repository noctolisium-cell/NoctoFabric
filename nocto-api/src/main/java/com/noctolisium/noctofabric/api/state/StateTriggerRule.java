package com.noctolisium.noctofabric.api.state;

import java.util.List;
import java.util.Map;

/**
 * Декларативное правило-триггер, связывающее события NoctoEventBus с переходами состояний в NoctoStateEngine.
 * Может регистрироваться из Java API сторонних модов или загружаться из JSON (config/noctofabric/state_triggers/*.json).
 */
public record StateTriggerRule(
        String id,
        TriggerKind triggerKind,
        String matchTarget,
        double maxHpPct,
        Map<String, String> requireStates,
        List<StateMutation> mutations,
        String environmentTag,
        String emitCustomEvent,
        boolean once
) {
    public enum TriggerKind {
        ZONE_ENTER,
        ZONE_LEAVE,
        ENTITY_HP_BELOW,
        STATE_CHANGED,
        INSTANCE_CREATED,
        CUSTOM_EVENT
    }

    /**
     * Одно изменение состояния при срабатывании триггера.
     * targetScope: WORLD / INSTANCE / PLAYER / ENTITY.
     */
    public record StateMutation(
            StateScope scope,
            String key,
            String value
    ) {}
}
