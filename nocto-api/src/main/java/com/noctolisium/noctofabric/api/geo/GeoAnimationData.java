package com.noctolisium.noctofabric.api.geo;

import java.util.List;
import java.util.Map;

/**
 * Распарсенный файл скелетных анимаций Blockbench (.animation.json, формат 1.8.0+).
 */
public record GeoAnimationData(Map<String, GeoAnimationClip> clips) {

    public enum LoopMode {
        ONCE,
        LOOP,
        HOLD_ON_LAST_FRAME
    }

    public enum LerpMode {
        LINEAR,
        CATMULLROM,
        STEP
    }

    public record Keyframe(
            float timeSec,
            float x,
            float y,
            float z,
            LerpMode lerpMode
    ) {}

    public record BoneTimeline(
            List<Keyframe> position,
            List<Keyframe> rotation,
            List<Keyframe> scale
    ) {}

    public record GeoAnimationClip(
            String name,
            float lengthSec,
            LoopMode loopMode,
            Map<String, BoneTimeline> bones
    ) {}

    public GeoAnimationClip getClip(String name) {
        return name == null ? null : clips.get(name);
    }
}
