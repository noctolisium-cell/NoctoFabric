package com.noctolisium.noctofabric.api.ui;

/**
 * Предустановленные экраны Minecraft для декларативного добавления или изменения кнопок через NoctoScreenRegistry.
 */
public enum ScreenTarget {
    TITLE("net.minecraft.client.gui.screens.TitleScreen"),
    PAUSE("net.minecraft.client.gui.screens.PauseScreen"),
    OPTIONS("net.minecraft.client.gui.screens.options.OptionsScreen"),
    CUSTOM("");

    private final String className;

    ScreenTarget(String className) {
        this.className = className;
    }

    public String className() {
        return className;
    }

    public boolean matches(String actualClassName, String customClassName) {
        if (actualClassName == null || actualClassName.isEmpty()) {
            return false;
        }
        if (this == CUSTOM) {
            return customClassName != null && !customClassName.isBlank()
                    && (actualClassName.equals(customClassName) || actualClassName.endsWith("." + customClassName));
        }
        return actualClassName.equals(this.className);
    }
}
