package com.noctolisium.noctofabric.api.cutscene;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Полная декларативная спецификация загрузочной катсцены NoctoFabric.
 * Может регистрироваться как через Java API (NoctoBuilders.loadingCutscene),
 * так и через JSON-конфиг (config/noctofabric_loading_cutscene.json) или ресурспаки модов.
 */
public record LoadingCutsceneSpec(
        String id,
        boolean enabled,
        int priority,
        Set<LoadingCutsceneTrigger> triggers,
        String dimensionFilter,
        List<CutsceneSlide> slides,
        int backgroundColor,
        int gradientBottomColor,
        int accentColor,
        float letterboxRatio,
        ProgressBarStyle progressBarStyle,
        boolean skippable,
        String skipHint,
        long minDurationMs,
        String soundEventId,
        boolean loop
) {
    public LoadingCutsceneSpec {
        id = (id == null || id.isBlank()) ? "noctofabric:default" : id.trim();
        triggers = (triggers == null || triggers.isEmpty())
                ? EnumSet.of(LoadingCutsceneTrigger.WORLD_JOIN, LoadingCutsceneTrigger.DIMENSION_CHANGE)
                : Set.copyOf(triggers);
        dimensionFilter = (dimensionFilter == null || dimensionFilter.isBlank()) ? "*" : dimensionFilter.trim();
        slides = slides == null ? List.of() : List.copyOf(slides);
        letterboxRatio = Math.max(0f, Math.min(0.22f, letterboxRatio));
        progressBarStyle = progressBarStyle == null ? ProgressBarStyle.BOTTOM_LINE : progressBarStyle;
        skipHint = (skipHint == null || skipHint.isBlank()) ? "ESC — пропустить" : skipHint;
        minDurationMs = Math.max(0L, minDurationMs);
        soundEventId = soundEventId == null ? "" : soundEventId.trim();
    }

    public boolean matches(LoadingCutsceneTrigger trigger, String dimensionId) {
        if (!enabled) return false;
        if (trigger != null && !triggers.contains(trigger)) return false;
        if ("*".equals(dimensionFilter)) return true;
        if (dimensionId == null || dimensionId.isBlank()) return false;
        return dimensionFilter.equalsIgnoreCase(dimensionId);
    }

    public long totalDurationMs() {
        long sum = 0L;
        for (CutsceneSlide s : slides) {
            sum += s.durationMs();
        }
        return Math.max(1000L, sum);
    }
}
