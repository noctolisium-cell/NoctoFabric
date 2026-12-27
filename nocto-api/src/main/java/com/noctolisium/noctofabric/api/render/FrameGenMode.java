package com.noctolisium.noctofabric.api.render;

/**
 * Поддерживаемые ядром режимы генерации кадров (Frame Generation).
 * HUD и текст всегда рисуются поверх сгенерированных кадров без артефактов.
 */
public enum FrameGenMode {
    OFF(1, false),
    FSR_3_FG(2, false),      // AMD FSR 3 Frame Generation (работает на Vulkan 26.4.1 и DX12 Interop)
    DLSS_FG_2X(2, true),     // NVIDIA DLSS 3 Frame Generation (2x)
    DLSS_FG_3X(3, true),     // NVIDIA DLSS 4 Multi Frame Generation (3x)
    DLSS_FG_4X(4, true),     // NVIDIA DLSS 4 Multi Frame Generation (4x)
    XESS_FG(2, true);        // Intel XeSS Frame Generation (DX12 Interop, SM 6.4+)

    private final int frameMultiplier;
    private final boolean prefersDx12Interop;

    FrameGenMode(int frameMultiplier, boolean prefersDx12Interop) {
        this.frameMultiplier = frameMultiplier;
        this.prefersDx12Interop = prefersDx12Interop;
    }

    public int frameMultiplier() {
        return frameMultiplier;
    }

    public boolean prefersDx12Interop() {
        return prefersDx12Interop;
    }
}
