package com.noctolisium.noctofabric.core.client.render;

import com.noctolisium.noctofabric.api.render.FrameGenMode;
import com.noctolisium.noctofabric.api.render.NoctoUpscalerConfig;
import com.noctolisium.noctofabric.api.render.RenderBackendMode;
import com.noctolisium.noctofabric.api.render.UpscalerProvider;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge.HaltonJitterResult;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Клиентский координатор ядрового апскейлера и генератора кадров (Vulkan 26.4.1 + опциональный DX12 Interop).
 * - Опрашивает нативный Rust-загрузчик DLL в config/noctofabric/upscalers/ без краша при отсутствии проприетарных библиотек;
 * - Разделяет проход мира (пониженное разрешение + джиттер Халтона) и проход HUD (всегда 100% натив без джиттера);
 * - Поддерживает динамическое разрешение под целевой FPS.
 */
public final class NoctoUpscalerRuntime {
    // Биты возможностей (синхронизированы с nocto-native/src/upscaler.rs)
    public static final int CAP_VULKAN_RUNTIME    = 1 << 0;
    public static final int CAP_DX12_INTEROP      = 1 << 1;
    public static final int CAP_NVIDIA_STREAMLINE = 1 << 2;
    public static final int CAP_DLSS_SR           = 1 << 3;
    public static final int CAP_DLSS_FG           = 1 << 4;
    public static final int CAP_FSR_VK            = 1 << 5;
    public static final int CAP_FSR_DX12          = 1 << 6;
    public static final int CAP_XESS_SR           = 1 << 7;
    public static final int CAP_XESS_FG           = 1 << 8;

    private static volatile int detectedCapsMask = 0;
    private static volatile Path upscalerDir;

    // Состояние текущего кадра (живёт на render-потоке клиента)
    private static int frameIndex = 0;
    private static boolean inWorldRenderPass = false;
    private static int renderWidth = 1920;
    private static int renderHeight = 1080;
    private static float jitterNdcX = 0.0f;
    private static float jitterNdcY = 0.0f;
    private static float mipLodBias = 0.0f;
    private static float dynamicScale = 1.0f;

    private NoctoUpscalerRuntime() {}

    public static void init() {
        upscalerDir = FabricLoader.getInstance().getConfigDir().resolve("noctofabric").resolve("upscalers");
        try {
            Files.createDirectories(upscalerDir);
        } catch (Exception ignored) {
        }

        detectedCapsMask = NoctoNativeBridge.probeUpscalerRuntimes(upscalerDir);
        NoctoFabricCore.LOGGER.info(
                "NoctoUpscalerRuntime | Папка DLL: {} | Vulkan={} | DX12Interop={} | DLSS={} | DLSS_FG={} | FSR_VK={} | FSR_DX12={} | XeSS={} | XeSS_FG={}",
                upscalerDir,
                hasCap(CAP_VULKAN_RUNTIME),
                hasCap(CAP_DX12_INTEROP),
                hasCap(CAP_DLSS_SR),
                hasCap(CAP_DLSS_FG),
                hasCap(CAP_FSR_VK),
                hasCap(CAP_FSR_DX12),
                hasCap(CAP_XESS_SR),
                hasCap(CAP_XESS_FG)
        );
    }

    public static boolean hasCap(int capBit) {
        return (detectedCapsMask & capBit) != 0;
    }

    public static int detectedCapsMask() {
        return detectedCapsMask;
    }

    public static Path upscalerDirectory() {
        return upscalerDir;
    }

    /**
     * Возвращает фактически доступный провайдер (с безопасным откатом на NATIVE_TAA, если vendor DLL отсутствует).
     */
    public static UpscalerProvider resolveActiveProvider() {
        UpscalerProvider requested = NoctoUpscalerConfig.provider();
        return switch (requested) {
            case OFF, NATIVE_TAA, FSR_1 -> requested;
            case DLSS_SR -> hasCap(CAP_DLSS_SR) ? UpscalerProvider.DLSS_SR : UpscalerProvider.NATIVE_TAA;
            case FSR_2, FSR_3 -> (hasCap(CAP_FSR_VK) || hasCap(CAP_FSR_DX12)) ? requested : UpscalerProvider.NATIVE_TAA;
            case FSR_4 -> (hasCap(CAP_FSR_DX12) && hasCap(CAP_DX12_INTEROP)) ? UpscalerProvider.FSR_4 : UpscalerProvider.NATIVE_TAA;
            case XESS -> hasCap(CAP_XESS_SR) ? UpscalerProvider.XESS : UpscalerProvider.NATIVE_TAA;
        };
    }

    /**
     * Возвращает фактически доступный режим генерации кадров с учётом бэкенда и найденных DLL.
     */
    public static FrameGenMode resolveActiveFrameGen() {
        FrameGenMode requested = NoctoUpscalerConfig.frameGenMode();
        RenderBackendMode backend = NoctoUpscalerConfig.renderBackend();
        return switch (requested) {
            case OFF -> FrameGenMode.OFF;
            case FSR_3_FG -> (hasCap(CAP_FSR_VK) || (backend == RenderBackendMode.VULKAN_DX12_INTEROP && hasCap(CAP_FSR_DX12)))
                    ? FrameGenMode.FSR_3_FG : FrameGenMode.OFF;
            case DLSS_FG_2X, DLSS_FG_3X, DLSS_FG_4X -> (hasCap(CAP_DLSS_FG) && hasCap(CAP_NVIDIA_STREAMLINE)
                    && backend == RenderBackendMode.VULKAN_DX12_INTEROP && hasCap(CAP_DX12_INTEROP))
                    ? requested : FrameGenMode.OFF;
            case XESS_FG -> (hasCap(CAP_XESS_FG) && backend == RenderBackendMode.VULKAN_DX12_INTEROP && hasCap(CAP_DX12_INTEROP))
                    ? FrameGenMode.XESS_FG : FrameGenMode.OFF;
        };
    }

    /**
     * Вызывается в начале рендера мира каждого кадра: обновляет масштаб мира и джиттер Халтона.
     * HUD и текст рисуются после endWorldPass() строго в 100% нативном разрешении.
     */
    public static void beginWorldPass(int displayWidth, int displayHeight, float lastFrameTimeMs) {
        inWorldRenderPass = true;
        UpscalerProvider active = resolveActiveProvider();
        if (active == UpscalerProvider.OFF) {
            renderWidth = displayWidth;
            renderHeight = displayHeight;
            jitterNdcX = 0.0f;
            jitterNdcY = 0.0f;
            mipLodBias = 0.0f;
            return;
        }

        float scale = NoctoUpscalerConfig.effectiveRenderScale();
        if (NoctoUpscalerConfig.dynamicResolution() && lastFrameTimeMs > 0.1f) {
            float targetMs = 1000.0f / NoctoUpscalerConfig.dynamicTargetFps();
            if (lastFrameTimeMs > targetMs * 1.08f) {
                dynamicScale = Math.max(0.50f, dynamicScale - 0.02f);
            } else if (lastFrameTimeMs < targetMs * 0.85f) {
                dynamicScale = Math.min(1.00f, dynamicScale + 0.01f);
            }
            scale = Math.clamp(scale * dynamicScale, 0.33f, 1.00f);
        }

        renderWidth = NoctoUpscalerConfig.computeRenderWidth(displayWidth, scale);
        renderHeight = NoctoUpscalerConfig.computeRenderHeight(displayHeight, scale);

        if (active.isTemporal()) {
            frameIndex++;
            HaltonJitterResult j = NoctoNativeBridge.computeHaltonJitter(
                    frameIndex, renderWidth, renderHeight, displayWidth, displayHeight
            );
            jitterNdcX = j.projNdcX();
            jitterNdcY = j.projNdcY();
            mipLodBias = j.mipLodBias();
        } else {
            jitterNdcX = 0.0f;
            jitterNdcY = 0.0f;
            mipLodBias = 0.0f;
        }
    }

    public static void endWorldPass() {
        inWorldRenderPass = false;
    }

    public static boolean shouldApplyWorldJitter() {
        return inWorldRenderPass && resolveActiveProvider().isTemporal();
    }

    public static float jitterNdcX() { return jitterNdcX; }
    public static float jitterNdcY() { return jitterNdcY; }
    public static float mipLodBias() { return mipLodBias; }
    public static int renderWidth() { return renderWidth; }
    public static int renderHeight() { return renderHeight; }

    public static String activeSummary() {
        return resolveActiveProvider().name()
                + " | FG=" + resolveActiveFrameGen().name()
                + " | Vulkan=" + (hasCap(CAP_VULKAN_RUNTIME) ? "OK" : "NO")
                + " | DX12=" + (hasCap(CAP_DX12_INTEROP) ? "OK" : "NO");
    }
}
