package com.noctolisium.noctofabric.api.ui;

/**
 * Правило модификации существующей ванильной или модовой кнопки на экране:
 * скрытие (например, скрыть кнопку Realms в готовой сборке) или переименование текста.
 */
public record ScreenButtonModifier(
        String id,
        ScreenTarget target,
        String customScreenClass,
        String matchTextContains,
        boolean hide,
        String newLabel,
        int priority
) {
    public ScreenButtonModifier {
        id = (id == null || id.isBlank()) ? "noctofabric:modifier" : id.trim();
        target = target == null ? ScreenTarget.TITLE : target;
        customScreenClass = customScreenClass == null ? "" : customScreenClass.trim();
        matchTextContains = matchTextContains == null ? "" : matchTextContains.trim();
        newLabel = newLabel == null ? "" : newLabel;
    }

    public boolean matchesScreen(String screenClassName) {
        return target.matches(screenClassName, customScreenClass);
    }
}
