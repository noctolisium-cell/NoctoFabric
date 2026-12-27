package com.noctolisium.noctofabric.api.cutscene;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Глобальный реестр загрузочных катсцен NoctoFabric.
 * Любой контент-мод может зарегистрировать свою катсцену (или кастомный рендерер) на загрузку мира,
 * смену измерения или сюжетное событие; побеждает подходящая катсцена с наибольшим priority.
 */
public final class NoctoLoadingCutsceneRegistry {
    public record RegisteredCutscene(LoadingCutsceneSpec spec, LoadingCutsceneRenderer customRenderer) {}

    private static final Map<String, RegisteredCutscene> REGISTRY = new ConcurrentHashMap<>();
    private static volatile boolean globallyEnabled = true;

    private NoctoLoadingCutsceneRegistry() {}

    public static void register(LoadingCutsceneSpec spec) {
        register(spec, null);
    }

    public static void register(LoadingCutsceneSpec spec, LoadingCutsceneRenderer customRenderer) {
        if (spec == null) return;
        REGISTRY.put(spec.id(), new RegisteredCutscene(spec, customRenderer));
    }

    public static void unregister(String id) {
        if (id != null) {
            REGISTRY.remove(id);
        }
    }

    public static boolean isGloballyEnabled() {
        return globallyEnabled;
    }

    public static void setGloballyEnabled(boolean enabled) {
        globallyEnabled = enabled;
    }

    public static List<RegisteredCutscene> getAll() {
        List<RegisteredCutscene> list = new ArrayList<>(REGISTRY.values());
        list.sort(Comparator.comparingInt((RegisteredCutscene r) -> r.spec().priority()).reversed());
        return List.copyOf(list);
    }

    public static Optional<RegisteredCutscene> getById(String id) {
        if (id == null) return Optional.empty();
        return Optional.ofNullable(REGISTRY.get(id));
    }

    /**
     * Быстрая проверка без аллокаций: есть ли хоть одна активная катсцена для данного триггера.
     * Если ни один мод и конфиг не зарегистрировали катсцену — ядро не вмешивается в ванильную загрузку.
     */
    public static boolean hasActiveFor(LoadingCutsceneTrigger trigger) {
        if (!globallyEnabled || REGISTRY.isEmpty()) {
            return false;
        }
        for (RegisteredCutscene entry : REGISTRY.values()) {
            if (entry.spec().enabled() && (trigger == null || entry.spec().triggers().contains(trigger))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Подбирает наиболее приоритетную активную катсцену для данного триггера и измерения.
     */
    public static Optional<RegisteredCutscene> resolve(LoadingCutsceneTrigger trigger, String dimensionId) {
        if (!globallyEnabled || REGISTRY.isEmpty()) {
            return Optional.empty();
        }
        RegisteredCutscene best = null;
        for (RegisteredCutscene entry : REGISTRY.values()) {
            if (!entry.spec().matches(trigger, dimensionId)) {
                continue;
            }
            if (best == null || entry.spec().priority() > best.spec().priority()) {
                best = entry;
            }
        }
        return Optional.ofNullable(best);
    }
}
