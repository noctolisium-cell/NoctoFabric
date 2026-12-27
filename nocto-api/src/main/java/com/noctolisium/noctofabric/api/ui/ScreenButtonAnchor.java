package com.noctolisium.noctofabric.api.ui;

/**
 * Способ размещения кнопки, добавляемой через NoctoScreenRegistry.
 */
public enum ScreenButtonAnchor {
    /** Нативная вставка в GridLayout.RowHelper экрана сразу после N-й кнопки (например, 4 = после Настройки графики / Управление). */
    GRID_AFTER_INDEX,
    /** Вставка в верхний левый угол экрана с отступами offsetX / offsetY. */
    TOP_LEFT,
    /** Вставка в верхний правый угол экрана с отступами offsetX / offsetY. */
    TOP_RIGHT,
    /** Вставка в нижний левый угол экрана с отступами offsetX / offsetY. */
    BOTTOM_LEFT,
    /** Вставка в нижний правый угол экрана с отступами offsetX / offsetY. */
    BOTTOM_RIGHT,
    /** Точные координаты (offsetX, offsetY). */
    ABSOLUTE
}
