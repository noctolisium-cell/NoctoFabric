package com.noctolisium.noctofabric.api.geo;

import com.noctolisium.noctofabric.api.geo.GeoAnimationData.BoneTimeline;
import com.noctolisium.noctofabric.api.geo.GeoAnimationData.GeoAnimationClip;
import com.noctolisium.noctofabric.api.geo.GeoAnimationData.Keyframe;
import com.noctolisium.noctofabric.api.geo.GeoAnimationData.LerpMode;
import com.noctolisium.noctofabric.api.geo.GeoAnimationData.LoopMode;

import java.util.List;

/**
 * Контроллер воспроизведения и плавного смешивания (cross-fade) скелетных анимаций Blockbench.
 * Работает без аллокаций на кадр: записывает трансформ кости напрямую в переданный буфер float[9].
 */
public final class GeoAnimationController {
    private String currentClip;
    private float currentTimeSec = 0.0f;

    private String previousClip;
    private float previousTimeSec = 0.0f;
    private float blendDurationSec = 0.0f;
    private float blendElapsedSec = 0.0f;

    private float speed = 1.0f;

    public void play(String clipName) {
        play(clipName, 0.15f);
    }

    /**
     * Переключает анимацию с плавным переходом (transitionSec = 0 для мгновенной смены).
     */
    public void play(String clipName, float transitionSec) {
        if (clipName == null || clipName.equals(currentClip)) {
            return;
        }
        if (currentClip != null && transitionSec > 0.001f) {
            previousClip = currentClip;
            previousTimeSec = currentTimeSec;
            blendDurationSec = transitionSec;
            blendElapsedSec = 0.0f;
        } else {
            previousClip = null;
            blendDurationSec = 0.0f;
        }
        currentClip = clipName;
        currentTimeSec = 0.0f;
    }

    public void forceRestart(String clipName) {
        previousClip = null;
        blendDurationSec = 0.0f;
        currentClip = clipName;
        currentTimeSec = 0.0f;
    }

    public void setSpeed(float playbackSpeed) {
        this.speed = Math.max(0.0f, playbackSpeed);
    }

    public String currentClip() {
        return currentClip;
    }

    public void advance(float deltaSeconds) {
        float dt = Math.max(0.0f, deltaSeconds) * speed;
        currentTimeSec += dt;
        if (previousClip != null) {
            previousTimeSec += dt;
            blendElapsedSec += deltaSeconds;
            if (blendElapsedSec >= blendDurationSec) {
                previousClip = null;
                blendDurationSec = 0.0f;
            }
        }
    }

    /**
     * Сэмплирует трансформ кости в массив out9:
     * [0..2]=pos(x,y,z), [3..5]=rotDeg(x,y,z), [6..8]=scale(x,y,z).
     */
    public void sampleBone(String boneName, GeoAnimationData data, float[] out9) {
        // Базовый нейтральный трансформ
        out9[0] = 0.0f; out9[1] = 0.0f; out9[2] = 0.0f;
        out9[3] = 0.0f; out9[4] = 0.0f; out9[5] = 0.0f;
        out9[6] = 1.0f; out9[7] = 1.0f; out9[8] = 1.0f;

        if (data == null || currentClip == null) {
            return;
        }
        GeoAnimationClip clip = data.getClip(currentClip);
        if (clip == null) {
            return;
        }

        sampleClip(clip, boneName, currentTimeSec, out9);

        if (previousClip != null && blendDurationSec > 0.001f) {
            GeoAnimationClip prev = data.getClip(previousClip);
            if (prev != null) {
                float[] prev9 = new float[]{0, 0, 0, 0, 0, 0, 1, 1, 1};
                sampleClip(prev, boneName, previousTimeSec, prev9);
                float alpha = Math.clamp(blendElapsedSec / blendDurationSec, 0.0f, 1.0f);
                for (int i = 0; i < 9; i++) {
                    out9[i] = prev9[i] + (out9[i] - prev9[i]) * alpha;
                }
            }
        }
    }

    private static void sampleClip(GeoAnimationClip clip, String boneName, float rawTime, float[] out9) {
        BoneTimeline timeline = clip.bones().get(boneName);
        if (timeline == null) {
            return;
        }
        float t = resolveClipTime(rawTime, clip.lengthSec(), clip.loopMode());
        sampleTrack(timeline.position(), t, out9, 0, 0.0f);
        sampleTrack(timeline.rotation(), t, out9, 3, 0.0f);
        sampleTrack(timeline.scale(), t, out9, 6, 1.0f);
    }

    private static float resolveClipTime(float rawTime, float lengthSec, LoopMode mode) {
        if (lengthSec <= 1e-5f) {
            return 0.0f;
        }
        return switch (mode) {
            case LOOP -> rawTime % lengthSec;
            case HOLD_ON_LAST_FRAME -> Math.min(rawTime, lengthSec);
            case ONCE -> rawTime >= lengthSec ? lengthSec : rawTime;
        };
    }

    private static void sampleTrack(List<Keyframe> keys, float time, float[] out, int offset, float defaultVal) {
        if (keys == null || keys.isEmpty()) {
            out[offset] = defaultVal;
            out[offset + 1] = defaultVal;
            out[offset + 2] = defaultVal;
            return;
        }
        int n = keys.size();
        if (n == 1 || time <= keys.getFirst().timeSec()) {
            Keyframe k = keys.getFirst();
            out[offset] = k.x();
            out[offset + 1] = k.y();
            out[offset + 2] = k.z();
            return;
        }
        if (time >= keys.getLast().timeSec()) {
            Keyframe k = keys.getLast();
            out[offset] = k.x();
            out[offset + 1] = k.y();
            out[offset + 2] = k.z();
            return;
        }

        int idx = 0;
        while (idx + 1 < n && keys.get(idx + 1).timeSec() < time) {
            idx++;
        }
        Keyframe k1 = keys.get(idx);
        Keyframe k2 = keys.get(idx + 1);
        float span = Math.max(1e-5f, k2.timeSec() - k1.timeSec());
        float u = Math.clamp((time - k1.timeSec()) / span, 0.0f, 1.0f);

        if (k1.lerpMode() == LerpMode.STEP) {
            out[offset] = k1.x();
            out[offset + 1] = k1.y();
            out[offset + 2] = k1.z();
        } else if (k1.lerpMode() == LerpMode.CATMULLROM) {
            Keyframe k0 = keys.get(Math.max(0, idx - 1));
            Keyframe k3 = keys.get(Math.min(n - 1, idx + 2));
            out[offset] = catmullRom(k0.x(), k1.x(), k2.x(), k3.x(), u);
            out[offset + 1] = catmullRom(k0.y(), k1.y(), k2.y(), k3.y(), u);
            out[offset + 2] = catmullRom(k0.z(), k1.z(), k2.z(), k3.z(), u);
        } else {
            out[offset] = k1.x() + (k2.x() - k1.x()) * u;
            out[offset + 1] = k1.y() + (k2.y() - k1.y()) * u;
            out[offset + 2] = k1.z() + (k2.z() - k1.z()) * u;
        }
    }

    private static float catmullRom(float p0, float p1, float p2, float p3, float t) {
        float t2 = t * t;
        float t3 = t2 * t;
        return 0.5f * (
                (2.0f * p1)
                + (-p0 + p2) * t
                + (2.0f * p0 - 5.0f * p1 + 4.0f * p2 - p3) * t2
                + (-p0 + 3.0f * p1 - 3.0f * p2 + p3) * t3
        );
    }
}
