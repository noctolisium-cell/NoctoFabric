package com.noctolisium.noctofabric.api.ui;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Декларативное описание кнопки, которую контент-мод или ядро добавляет на экран Minecraft
 * без написания собственных Mixin-классов.
 */
public record ScreenButtonSpec(
        String id,
        ScreenTarget target,
        String customScreenClass,
        ScreenButtonAnchor anchor,
        int gridAfterIndex,
        int offsetX,
        int offsetY,
        int width,
        int height,
        int priority,
        Supplier<String> labelSupplier,
        Consumer<Object> onClick,
        BooleanSupplier visibleWhen
) {
    public ScreenButtonSpec {
        id = (id == null || id.isBlank()) ? "noctofabric:button" : id.trim();
        target = target == null ? ScreenTarget.OPTIONS : target;
        customScreenClass = customScreenClass == null ? "" : customScreenClass.trim();
        anchor = anchor == null ? ScreenButtonAnchor.TOP_RIGHT : anchor;
        width = width <= 0 ? 150 : width;
        height = height <= 0 ? 20 : height;
        String finalId = id;
        labelSupplier = labelSupplier == null ? () -> finalId : labelSupplier;
        onClick = onClick == null ? s -> {} : onClick;
        visibleWhen = visibleWhen == null ? () -> true : visibleWhen;
    }

    public boolean matchesScreen(String screenClassName) {
        return target.matches(screenClassName, customScreenClass);
    }
}
