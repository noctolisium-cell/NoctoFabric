package com.noctolisium.noctofabric.api.combat;

/**
 * Описание 3D-телеграфа зоны атаки, отправляемого с сервера на клиент одной строкой.
 */
public record TelegraphSpec(
        String id,
        TelegraphShape shape,
        double x,
        double y,
        double z,
        float yawDeg,
        float radiusOrLength,
        float widthOrInnerRadius,
        float angleDeg,
        int durationTicks,
        int argbColor
) {
    public TelegraphSpec {
        id = (id == null || id.isBlank()) ? "tg_" + System.nanoTime() : id;
        shape = shape == null ? TelegraphShape.CIRCLE : shape;
        durationTicks = Math.max(1, durationTicks);
        argbColor = argbColor == 0 ? 0xCCF43F5E : argbColor;
    }
}
