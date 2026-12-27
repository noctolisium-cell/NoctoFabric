package com.noctolisium.noctofabric.api.cutscene;

/**
 * Контекст кадра для кастомного рендерера загрузочной катсцены (шейдеры, видеодекодеры, 3D-сцены).
 * Поле graphicsHandle передаёт экземпляр GuiGraphicsExtractor на клиенте без жёсткой привязки nocto-api к клиентским классам MC.
 */
public record LoadingCutsceneRenderContext(
        Object graphicsHandle,
        int screenWidth,
        int screenHeight,
        long elapsedMs,
        float loadingProgress,
        int slideIndex,
        float slideAlpha,
        LoadingCutsceneSpec spec
) {}
