package com.noctolisium.noctofabric.api.cutscene;

/**
 * Кастомный рендерер загрузочной катсцены.
 * Позволяет контент-модам или видео-аддонам полностью взять на себя отрисовку каждого кадра
 * (например, проигрывание видеоролика, GLSL-шейдера или 3D-сцены).
 */
@FunctionalInterface
public interface LoadingCutsceneRenderer {
    /**
     * @return true, если кастомный рендерер полностью отрисовал кадр (отменяет стандартный рендер слайдов);
     *         false, если нужно отрисовать стандартные слайды и наложить этот рендерер поверх.
     */
    boolean render(LoadingCutsceneRenderContext ctx);
}
