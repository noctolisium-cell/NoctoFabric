package com.noctolisium.noctofabric.api.render;

/**
 * Поддерживаемые ядром провайдеры масштабирования разрешения (без трассировки лучей).
 */
public enum UpscalerProvider {
    OFF(false, false, false),
    DLSS_SR(true, true, false),      // NVIDIA DLSS 2/3/3.5/4 Super Resolution + DLAA (RTX)
    FSR_1(false, false, false),      // AMD FSR 1 (пространственный, любая GPU)
    FSR_2(true, false, false),       // AMD FSR 2 (темпоральный, любая GPU)
    FSR_3(true, false, false),       // AMD FSR 3 (темпоральный, любая GPU)
    FSR_4(true, false, true),        // AMD FSR 4 (RDNA 4 / DX12 Interop)
    XESS(true, false, false),        // Intel XeSS (DP4a / XMX)
    NATIVE_TAA(true, false, false);  // Встроенный темпоральный fallback ядра без внешних DLL

    private final boolean temporal;
    private final boolean requiresNvidiaRtx;
    private final boolean requiresDx12Interop;

    UpscalerProvider(boolean temporal, boolean requiresNvidiaRtx, boolean requiresDx12Interop) {
        this.temporal = temporal;
        this.requiresNvidiaRtx = requiresNvidiaRtx;
        this.requiresDx12Interop = requiresDx12Interop;
    }

    public boolean isTemporal() {
        return temporal;
    }

    public boolean requiresNvidiaRtx() {
        return requiresNvidiaRtx;
    }

    public boolean requiresDx12Interop() {
        return requiresDx12Interop;
    }
}
