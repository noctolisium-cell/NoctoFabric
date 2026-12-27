package com.noctolisium.noctofabric.api.client;

/**
 * Бинд клавиши или сочетания клавиш (модификаторы Ctrl / Shift / Alt + основная клавиша GLFW).
 * Используется системой биндов NoctoKeybindRegistry и визуализацией 100% клавиатуры NoctoKeyboardScreen.
 */
public final class KeyChordBind {
    public static final int MOD_SHIFT = 1 << 0;
    public static final int MOD_CTRL  = 1 << 1;
    public static final int MOD_ALT   = 1 << 2;

    private final String id;
    private final String displayName;
    private final String category;
    private final int defaultKeyCode;
    private final int defaultModifiers;

    private volatile int keyCode;
    private volatile int modifiers;

    public KeyChordBind(String id, String displayName, String category, int defaultKeyCode, int defaultModifiers) {
        this.id = id;
        this.displayName = displayName;
        this.category = category;
        this.defaultKeyCode = defaultKeyCode;
        this.defaultModifiers = defaultModifiers;
        this.keyCode = defaultKeyCode;
        this.modifiers = defaultModifiers;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public String category() { return category; }
    public int defaultKeyCode() { return defaultKeyCode; }
    public int defaultModifiers() { return defaultModifiers; }
    public int keyCode() { return keyCode; }
    public int modifiers() { return modifiers; }

    public void setBinding(int newKeyCode, int newModifiers) {
        this.keyCode = newKeyCode;
        this.modifiers = newModifiers & (MOD_SHIFT | MOD_CTRL | MOD_ALT);
    }

    public void resetToDefault() {
        this.keyCode = defaultKeyCode;
        this.modifiers = defaultModifiers;
    }

    public void unbind() {
        this.keyCode = -1;
        this.modifiers = 0;
    }

    public boolean isBound() {
        return keyCode > 0;
    }

    public boolean isChord() {
        return modifiers != 0;
    }

    public boolean involvesKey(int glfwKeyCode) {
        if (keyCode == glfwKeyCode) {
            return true;
        }
        // Также показываем сочетания при клике на клавишу-модификатор (Shift / Ctrl / Alt)
        if ((modifiers & MOD_SHIFT) != 0 && (glfwKeyCode == 340 || glfwKeyCode == 344)) {
            return true;
        }
        if ((modifiers & MOD_CTRL) != 0 && (glfwKeyCode == 341 || glfwKeyCode == 345)) {
            return true;
        }
        if ((modifiers & MOD_ALT) != 0 && (glfwKeyCode == 342 || glfwKeyCode == 346)) {
            return true;
        }
        return false;
    }

    public String formatChord(String keyLabel) {
        if (!isBound()) {
            return "Не назначено";
        }
        StringBuilder sb = new StringBuilder();
        if ((modifiers & MOD_CTRL) != 0) sb.append("Ctrl + ");
        if ((modifiers & MOD_SHIFT) != 0) sb.append("Shift + ");
        if ((modifiers & MOD_ALT) != 0) sb.append("Alt + ");
        sb.append(keyLabel);
        return sb.toString();
    }
}
