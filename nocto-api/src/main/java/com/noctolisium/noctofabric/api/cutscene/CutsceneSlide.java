package com.noctolisium.noctofabric.api.cutscene;

import java.util.List;

/**
 * Один кадр / сцена загрузочной катсцены.
 * Поддерживает как статичный арт с кинематографичным Ken Burns (зум + панорамирование),
 * так и покадровую анимацию (frameTextures + fps) и субтитры с эффектом печатной машинки.
 */
public record CutsceneSlide(
        long durationMs,
        long fadeMs,
        String textureId,
        List<String> frameTextures,
        float fps,
        String title,
        String subtitle,
        String tip,
        float typewriterCharsPerSec,
        float zoomStart,
        float zoomEnd,
        float panX,
        float panY
) {
    public CutsceneSlide {
        durationMs = Math.max(500L, durationMs);
        fadeMs = Math.max(0L, Math.min(fadeMs, durationMs / 2));
        textureId = textureId == null ? "" : textureId.trim();
        frameTextures = frameTextures == null ? List.of() : List.copyOf(frameTextures);
        fps = fps <= 0f ? 24f : fps;
        title = title == null ? "" : title;
        subtitle = subtitle == null ? "" : subtitle;
        tip = tip == null ? "" : tip;
        typewriterCharsPerSec = Math.max(0f, typewriterCharsPerSec);
        zoomStart = zoomStart <= 0f ? 1.0f : zoomStart;
        zoomEnd = zoomEnd <= 0f ? 1.06f : zoomEnd;
    }

    public static CutsceneSlide simple(String title, String subtitle, String tip, long durationMs) {
        return new CutsceneSlide(durationMs, 600L, "", List.of(), 24f, title, subtitle, tip, 42f, 1.0f, 1.06f, 0f, 0f);
    }

    public static CutsceneSlide withTexture(String textureId, String title, String subtitle, long durationMs) {
        return new CutsceneSlide(durationMs, 600L, textureId, List.of(), 24f, title, subtitle, "", 42f, 1.0f, 1.08f, 0.02f, 0f);
    }

    public static CutsceneSlide animatedFrames(List<String> frames, float fps, String title, String subtitle, long durationMs) {
        return new CutsceneSlide(durationMs, 400L, "", frames, fps, title, subtitle, "", 45f, 1.0f, 1.0f, 0f, 0f);
    }
}
