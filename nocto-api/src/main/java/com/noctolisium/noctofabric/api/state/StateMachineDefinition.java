package com.noctolisium.noctofabric.api.state;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Описание конечного автомата (State Machine) для конкретного ключа состояния (например, фазы босса или главы сюжета).
 * Позволяет контент-модам задать допустимые переходы без прошивки логики в ядро.
 */
public final class StateMachineDefinition {
    private final String key;
    private final StateScope scope;
    private final String initialValue;
    private final Map<String, Set<String>> transitions;

    public StateMachineDefinition(
            String key,
            StateScope scope,
            String initialValue,
            Map<String, Set<String>> transitions
    ) {
        this.key = key;
        this.scope = scope == null ? StateScope.WORLD : scope;
        this.initialValue = initialValue;
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        if (transitions != null) {
            for (var e : transitions.entrySet()) {
                copy.put(e.getKey(), Collections.unmodifiableSet(new LinkedHashSet<>(e.getValue())));
            }
        }
        this.transitions = Collections.unmodifiableMap(copy);
    }

    public String key() {
        return key;
    }

    public StateScope scope() {
        return scope;
    }

    public String initialValue() {
        return initialValue;
    }

    public Map<String, Set<String>> transitions() {
        return transitions;
    }

    /**
     * Проверяет, разрешён ли переход fromValue -> toValue.
     * Если для fromValue не задана запись (или карта переходов пуста), переход разрешён свободно.
     */
    public boolean canTransition(String fromValue, String toValue) {
        if (toValue == null) {
            return true;
        }
        if (transitions.isEmpty()) {
            return true;
        }
        String effectiveFrom = (fromValue == null || fromValue.isBlank()) ? initialValue : fromValue;
        if (effectiveFrom == null) {
            return true;
        }
        Set<String> allowed = transitions.get(effectiveFrom);
        if (allowed == null) {
            return false;
        }
        return allowed.contains(toValue) || allowed.contains("*");
    }

    public static Builder builder(String key, StateScope scope, String initialValue) {
        return new Builder(key, scope, initialValue);
    }

    public static final class Builder {
        private final String key;
        private final StateScope scope;
        private final String initialValue;
        private final Map<String, Set<String>> transitions = new LinkedHashMap<>();

        private Builder(String key, StateScope scope, String initialValue) {
            this.key = key;
            this.scope = scope;
            this.initialValue = initialValue;
        }

        public Builder allow(String from, String... to) {
            Set<String> set = transitions.computeIfAbsent(from, _ -> new LinkedHashSet<>());
            if (to != null) {
                for (String t : to) {
                    if (t != null && !t.isBlank()) {
                        set.add(t);
                    }
                }
            }
            return this;
        }

        public StateMachineDefinition build() {
            return new StateMachineDefinition(key, scope, initialValue, transitions);
        }
    }
}
