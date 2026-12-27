package com.noctolisium.noctofabric.api.render;

/**
 * Стандартные пресеты качества для DLSS, FSR и XeSS (единая шкала коэффициентов рендера).
 */
public enum UpscalerQualityPreset {
    NATIVE_AA(1.00f),          // DLAA / FSR Native AA / XeSS Native AA (100% натив)
    ULTRA_QUALITY(1.30f),      // ~77% разрешения
    QUALITY(1.50f),            // ~66.7% разрешения
    BALANCED(1.70f),           // ~58.8% разрешения
    PERFORMANCE(2.00f),        // 50% разрешения
    ULTRA_PERFORMANCE(3.00f),  // 33.3% разрешения (для 4K/тяжёлых сцен)
    CUSTOM(1.00f);             // Ручной масштаб (0.25 .. 2.00)

    private final float divisor;

    UpscalerQualityPreset(float divisor) {
        this.divisor = divisor;
    }

    /**
     * Во сколько раз уменьшается каждая ось (1.5 -> renderWidth = displayWidth / 1.5).
     */
    public float divisor() {
        return divisor;
    }

    /**
     * Множитель разрешения рендера мира (например, 0.6667 для QUALITY).
     */
    public float scaleFactor() {
        return 1.0f / divisor;
    }
}
