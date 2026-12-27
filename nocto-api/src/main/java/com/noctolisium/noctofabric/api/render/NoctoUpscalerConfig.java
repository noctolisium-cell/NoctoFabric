package com.noctolisium.noctofabric.api.render;

/**
 * Единая публичная точка управления апскейлерами (DLSS / FSR / XeSS) и генератором кадров в NoctoFabric.
 * Любой сторонний мод настроек или лаунчер переключает режим в 1 строку.
 */
public final class NoctoUpscalerConfig {
    private static volatile RenderBackendMode renderBackend = RenderBackendMode.VULKAN_NATIVE;
    private static volatile UpscalerProvider provider = UpscalerProvider.OFF;
    private static volatile UpscalerQualityPreset qualityPreset = UpscalerQualityPreset.QUALITY;
    private static volatile FrameGenMode frameGenMode = FrameGenMode.OFF;

    private static volatile float customRenderScale = 0.67f; // 0.25 .. 2.00 (активно при CUSTOM)
    private static volatile float sharpness = 0.50f;         // 0.00 .. 1.00
    private static volatile boolean separateHudScale = true; // Мир в масштабе апскейлера, HUD/текст строго в 100% нативе
    private static volatile boolean dynamicResolution = false;
    private static volatile int dynamicTargetFps = 120;

    private NoctoUpscalerConfig() {}

    public static void setUpscaler(UpscalerProvider newProvider, UpscalerQualityPreset preset) {
        provider = newProvider != null ? newProvider : UpscalerProvider.OFF;
        if (preset != null) {
            qualityPreset = preset;
        }
    }

    public static void setRenderBackend(RenderBackendMode backend) {
        renderBackend = backend != null ? backend : RenderBackendMode.VULKAN_NATIVE;
    }

    public static void setFrameGen(FrameGenMode mode) {
        frameGenMode = mode != null ? mode : FrameGenMode.OFF;
    }

    public static void setCustomRenderScale(float scale) {
        customRenderScale = Math.clamp(scale, 0.25f, 2.00f);
    }

    public static void setSharpness(float value) {
        sharpness = Math.clamp(value, 0.0f, 1.0f);
    }

    public static void setSeparateHudScale(boolean separate) {
        separateHudScale = separate;
    }

    public static void setDynamicResolution(boolean enabled, int targetFps) {
        dynamicResolution = enabled;
        dynamicTargetFps = Math.clamp(targetFps, 30, 360);
    }

    public static RenderBackendMode renderBackend() { return renderBackend; }
    public static UpscalerProvider provider() { return provider; }
    public static UpscalerQualityPreset qualityPreset() { return qualityPreset; }
    public static FrameGenMode frameGenMode() { return frameGenMode; }
    public static float sharpness() { return sharpness; }
    public static boolean separateHudScale() { return separateHudScale; }
    public static boolean dynamicResolution() { return dynamicResolution; }
    public static int dynamicTargetFps() { return dynamicTargetFps; }

    public static boolean isUpscalerActive() {
        return provider != UpscalerProvider.OFF;
    }

    public static boolean isTemporalActive() {
        return provider.isTemporal();
    }

    public static float effectiveRenderScale() {
        if (provider == UpscalerProvider.OFF) {
            return 1.0f;
        }
        if (qualityPreset == UpscalerQualityPreset.CUSTOM) {
            return customRenderScale;
        }
        return qualityPreset.scaleFactor();
    }

    public static int computeRenderWidth(int displayWidth, float scale) {
        return Math.max(64, Math.round(displayWidth * Math.clamp(scale, 0.25f, 2.00f)));
    }

    public static int computeRenderHeight(int displayHeight, float scale) {
        return Math.max(64, Math.round(displayHeight * Math.clamp(scale, 0.25f, 2.00f)));
    }
}
