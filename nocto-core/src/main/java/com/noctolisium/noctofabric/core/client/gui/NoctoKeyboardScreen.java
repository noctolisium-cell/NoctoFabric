package com.noctolisium.noctofabric.core.client.gui;

import com.mojang.blaze3d.platform.InputConstants;
import com.noctolisium.noctofabric.api.client.KeyChordBind;
import com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry;
import com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry.BoundEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Визуальный менеджер биндов на базе ПОЛНОРАЗМЕРНОЙ 100% ANSI-клавиатуры (104 клавиши: F-ряд, основной блок, навигация, стрелки, Numpad).
 * - Клик по любой клавише показывает все привязанные к ней ванильные и модовые бинды + все сочетания клавиш (Ctrl/Shift/Alt + клавиша).
 * - Цветовая индикация клавиш: свободна / 1 бинд / 2+ бинда или конфликт.
 * - Интерактивное переназначение (включая запись комбинаций с модификаторами) прямо из инспектора клавиши.
 */
public final class NoctoKeyboardScreen extends Screen {
    private static final int BG_DIM = 0xC4080C12;
    private static final int PANEL_BG = 0xEB0F1722;
    private static final int PANEL_BORDER = 0xFF283A4E;
    private static final int KEY_FREE_BG = 0xFF1B2432;
    private static final int KEY_ONE_BG = 0xFF14425E;
    private static final int KEY_MULTI_BG = 0xFF5E3A14;
    private static final int KEY_CONFLICT_BG = 0xFF6E1A22;
    private static final int KEY_CONFLICT_EDGE = 0xFFEF4444;
    private static final int KEY_SELECTED_EDGE = 0xFF38BDF8;
    private static final int KEY_EDGE = 0xFF334155;
    private static final int TEXT_MAIN = 0xFFE2E8F0;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final int TEXT_ACCENT = 0xFF38BDF8;
    private static final int TEXT_WARN = 0xFFFBBF24;
    private static final int TEXT_CONFLICT = 0xFFF87171;
    private static final int TEXT_OK = 0xFF4ADE80;

    private enum FilterCategory {
        ALL("Все"),
        NOCTO("NoctoFabric"),
        PARTY("Отряд"),
        MINECRAFT("Minecraft"),
        CONFLICTS("Конфликты");

        final String label;
        FilterCategory(String label) { this.label = label; }
    }

    private record KeySpec(String label, int glfwKey, float units) {}

    // Полная 100% раскладка (6 рядов, ширина 22.5u: 15u основной + 0.5u зазор + 3u навигация + 0.5u зазор + 4u Numpad)
    private static final List<List<KeySpec>> FULL_100_LAYOUT = buildFull100Layout();

    private final Screen parent;
    private int selectedGlfwKey = InputConstants.KEY_1;
    private FilterCategory activeFilter = FilterCategory.ALL;
    private BoundEntry capturingEntry = null;
    private String statusMessage = "Нажмите на любую клавишу на клавиатуре, чтобы увидеть все бинды, сочетания и конфликты";

    public NoctoKeyboardScreen(Screen parent) {
        super(Component.literal("Клавиатура 100% — Бинды NoctoFabric"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(new NoctoKeyboardScreen(parent));
        }
    }

    @Override
    protected void init() {
        clearWidgets();

        // Расчёт масштаба 100% клавиатуры под текущее окно
        float totalUnits = 23.0f;
        int kbAvailW = Math.min(this.width - 24, 620);
        float unitPx = Math.max(14.0f, kbAvailW / totalUnits);
        int rowH = Math.max(15, Math.min(20, Math.round(unitPx * 0.86f)));
        int gapY = 2;

        int kbWidthPx = Math.round(totalUnits * unitPx);
        int startX = (this.width - kbWidthPx) / 2;

        // Панель фильтров по категориям и конфликтам
        FilterCategory[] filters = FilterCategory.values();
        int filterY = 24;
        int filterGap = 4;
        int filterW = Math.max(50, (kbWidthPx - filterGap * (filters.length - 1)) / filters.length);
        for (int f = 0; f < filters.length; f++) {
            FilterCategory cat = filters[f];
            String txt = (cat == activeFilter ? "▸ " : "") + cat.label;
            addRenderableWidget(Button.builder(
                    Component.literal(txt),
                    b -> {
                        this.activeFilter = cat;
                        this.capturingEntry = null;
                        this.init();
                    }
            ).bounds(startX + f * (filterW + filterGap), filterY, filterW, 16).build());
        }

        int startY = 44;

        for (int r = 0; r < FULL_100_LAYOUT.size(); r++) {
            List<KeySpec> row = FULL_100_LAYOUT.get(r);
            float cursorUnits = 0f;
            int y = startY + r * (rowH + gapY) + (r == 0 ? 0 : 4);
            for (KeySpec ks : row) {
                if (ks.glfwKey() < 0) {
                    cursorUnits += ks.units();
                    continue;
                }
                int x = startX + Math.round(cursorUnits * unitPx);
                int w = Math.max(12, Math.round(ks.units() * unitPx) - 2);
                addRenderableWidget(new KeyCapButton(x, y, w, rowH, ks.label(), ks.glfwKey()));
                cursorUnits += ks.units();
            }
        }

        // Инспектор выбранной клавиши (нижняя зона)
        int inspectorTop = startY + FULL_100_LAYOUT.size() * (rowH + gapY) + 26;
        List<BoundEntry> boundEntries = filteredBindingsForKey(selectedGlfwKey);
        int rowY = inspectorTop + 16;
        int maxRows = Math.max(1, (this.height - 36 - rowY) / 22);

        for (int i = 0; i < Math.min(boundEntries.size(), maxRows); i++) {
            BoundEntry entry = boundEntries.get(i);
            int btnRightX = startX + kbWidthPx;

            addRenderableWidget(Button.builder(
                    Component.literal(capturingEntry == entry ? "Нажмите клавишу..." : "Переназначить"),
                    b -> {
                        this.capturingEntry = entry;
                        this.statusMessage = "Нажмите новую клавишу (или Ctrl/Shift/Alt + клавиша), ESC — отмена";
                        this.init();
                    }
            ).bounds(btnRightX - 156, rowY - 2, 92, 18).build());

            addRenderableWidget(Button.builder(
                    Component.literal("Сброс"),
                    b -> {
                        if (entry.isNoctoBind() && entry.noctoBind() != null) {
                            entry.noctoBind().resetToDefault();
                        } else if (entry.vanillaMapping() != null) {
                            entry.vanillaMapping().setKey(entry.vanillaMapping().getDefaultKey());
                            net.minecraft.client.KeyMapping.resetMapping();
                        }
                        this.capturingEntry = null;
                        this.statusMessage = "Бинд сброшен по умолчанию";
                        this.init();
                    }
            ).bounds(btnRightX - 60, rowY - 2, 56, 18).build());

            rowY += 22;
        }

        // Нижняя панель кнопок
        int footerY = this.height - 26;
        int btnW = Math.min(140, (kbWidthPx - 16) / 3);
        addRenderableWidget(Button.builder(
                Component.literal("Сохранить бинды"),
                b -> {
                    boolean ok = NoctoKeybindRegistry.saveToDisk();
                    if (this.minecraft != null && this.minecraft.options != null) {
                        this.minecraft.options.save();
                    }
                    this.statusMessage = ok ? "Бинды сохранены в config/noctofabric_keybinds.properties" : "Ошибка сохранения биндов";
                }
        ).bounds(startX, footerY, btnW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Сбросить Nocto"),
                b -> {
                    NoctoKeybindRegistry.resetAllToDefaults();
                    this.capturingEntry = null;
                    this.statusMessage = "Все бинды NoctoFabric сброшены";
                    this.init();
                }
        ).bounds(startX + btnW + 8, footerY, btnW, 18).build());

        addRenderableWidget(Button.builder(
                Component.literal("Закрыть"),
                b -> onClose()
        ).bounds(startX + kbWidthPx - btnW, footerY, btnW, 18).build());
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (capturingEntry != null) {
            int keyCode = event.key();
            if (keyCode == InputConstants.KEY_ESCAPE) {
                capturingEntry = null;
                statusMessage = "Переназначение отменено";
                init();
                return true;
            }
            // Ждём основную клавишу, если нажали только модификатор
            if (isModifierKey(keyCode)) {
                return true;
            }
            int mods = NoctoKeybindRegistry.readCurrentModifiers();
            if (capturingEntry.isNoctoBind() && capturingEntry.noctoBind() != null) {
                capturingEntry.noctoBind().setBinding(keyCode, mods);
                selectedGlfwKey = keyCode;
                statusMessage = "Назначено: " + capturingEntry.noctoBind().formatChord(NoctoKeybindRegistry.keyDisplayName(keyCode));
            } else if (capturingEntry.vanillaMapping() != null) {
                capturingEntry.vanillaMapping().setKey(InputConstants.Type.KEYBOARD.getOrCreate(keyCode));
                net.minecraft.client.KeyMapping.resetMapping();
                selectedGlfwKey = keyCode;
                statusMessage = "Ванильный бинд обновлён: " + NoctoKeybindRegistry.keyDisplayName(keyCode);
            }
            capturingEntry = null;
            init();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, BG_DIM);

        float totalUnits = 23.0f;
        int kbAvailW = Math.min(this.width - 24, 620);
        float unitPx = Math.max(14.0f, kbAvailW / totalUnits);
        int rowH = Math.max(15, Math.min(20, Math.round(unitPx * 0.86f)));
        int gapY = 2;
        int kbWidthPx = Math.round(totalUnits * unitPx);
        int startX = (this.width - kbWidthPx) / 2;

        g.fill(startX - 8, 6, startX + kbWidthPx + 8, this.height - 4, PANEL_BORDER);
        g.fill(startX - 7, 7, startX + kbWidthPx + 7, this.height - 5, PANEL_BG);

        String title = "NoctoFabric — Клавиатура 100% (нажмите клавишу для просмотра биндов и сочетаний)";
        g.text(this.font, Component.literal(title), (this.width - this.font.width(title)) / 2, 13, TEXT_ACCENT, false);

        // Панель инспектора выбранной клавиши
        int inspectorTop = 44 + FULL_100_LAYOUT.size() * (rowH + gapY) + 10;
        g.fill(startX, inspectorTop, startX + kbWidthPx, inspectorTop + 1, PANEL_BORDER);

        List<BoundEntry> allOnKey = NoctoKeybindRegistry.findAllBindingsForKey(selectedGlfwKey);
        List<BoundEntry> entries = filteredBindingsForKey(selectedGlfwKey);
        boolean conflict = hasExactConflict(selectedGlfwKey, allOnKey);
        String keyName = NoctoKeybindRegistry.keyDisplayName(selectedGlfwKey);
        String header = "Клавиша [" + keyName + "] | Фильтр: " + activeFilter.label + " | Показано: " + entries.size()
                + (conflict ? "  [ЕСТЬ КОНФЛИКТ!]" : "");
        int headerColor = conflict ? TEXT_CONFLICT : (entries.size() > 1 ? TEXT_WARN : TEXT_ACCENT);
        g.text(this.font, Component.literal(header), startX + 2, inspectorTop + 5, headerColor, false);

        int rowY = inspectorTop + 20;
        int maxRows = Math.max(1, (this.height - 36 - rowY) / 22);
        if (entries.isEmpty()) {
            g.text(this.font, Component.literal("По текущему фильтру на этой клавише привязок нет."), startX + 4, rowY + 3, TEXT_SUB, false);
        } else {
            for (int i = 0; i < Math.min(entries.size(), maxRows); i++) {
                BoundEntry e = entries.get(i);
                boolean isConflict = isConflictingEntry(selectedGlfwKey, e, allOnKey);
                String tag = isConflict ? "[КОНФЛИКТ] " : (e.isChord() ? "[Сочетание] " : "[" + e.sourceLabel() + "] ");
                String line = tag + e.chordDisplay() + "  →  " + e.displayName();
                int color = isConflict ? TEXT_CONFLICT : (e.isChord() ? TEXT_WARN : TEXT_MAIN);
                g.text(this.font, Component.literal(line), startX + 4, rowY + 3, color, false);
                rowY += 22;
            }
        }

        if (statusMessage != null && !statusMessage.isEmpty()) {
            g.text(this.font, Component.literal(statusMessage), startX, this.height - 38, TEXT_OK, false);
        }

        super.extractRenderState(g);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private List<BoundEntry> filteredBindingsForKey(int glfwKey) {
        List<BoundEntry> all = NoctoKeybindRegistry.findAllBindingsForKey(glfwKey);
        if (activeFilter == FilterCategory.ALL) {
            return all;
        }
        List<BoundEntry> filtered = new ArrayList<>();
        for (BoundEntry e : all) {
            boolean match = switch (activeFilter) {
                case ALL -> true;
                case NOCTO -> e.isNoctoBind();
                case PARTY -> e.isNoctoBind() && e.noctoBind() != null
                        && (e.bindId().startsWith("nocto.hero_swap_") || e.noctoBind().category().contains("Отряд"));
                case MINECRAFT -> !e.isNoctoBind();
                case CONFLICTS -> isConflictingEntry(glfwKey, e, all);
            };
            if (match) {
                filtered.add(e);
            }
        }
        return filtered;
    }

    /**
     * Проверяет реальный конфликт: 2+ привязки с одинаковой основной клавишей и одинаковой маской модификаторов.
     * Например, '1' (хотбар) и 'Alt+1' (свап героя) НЕ считаются конфликтом.
     */
    private static boolean hasExactConflict(int glfwKey, List<BoundEntry> allOnKey) {
        for (BoundEntry e : allOnKey) {
            if (isConflictingEntry(glfwKey, e, allOnKey)) {
                return true;
            }
        }
        return false;
    }

    private static boolean isConflictingEntry(int glfwKey, BoundEntry target, List<BoundEntry> allOnKey) {
        Integer targetSig = primarySignature(glfwKey, target);
        if (targetSig == null) {
            return false;
        }
        int same = 0;
        for (BoundEntry other : allOnKey) {
            Integer sig = primarySignature(glfwKey, other);
            if (targetSig.equals(sig)) {
                same++;
                if (same >= 2) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Integer primarySignature(int glfwKey, BoundEntry entry) {
        if (entry.isNoctoBind() && entry.noctoBind() != null) {
            if (entry.noctoBind().keyCode() != glfwKey) {
                return null;
            }
            return entry.noctoBind().modifiers();
        }
        return 0;
    }

    private static boolean isModifierKey(int key) {
        return key == InputConstants.KEY_LSHIFT || key == InputConstants.KEY_RSHIFT
                || key == InputConstants.KEY_LCONTROL || key == InputConstants.KEY_RCONTROL
                || key == InputConstants.KEY_LALT || key == InputConstants.KEY_RALT;
    }

    private final class KeyCapButton extends Button.Plain {
        private final String capLabel;
        private final int glfwKey;

        KeyCapButton(int x, int y, int w, int h, String label, int glfwKey) {
            super(x, y, w, h, Component.literal(label), b -> {
                selectedGlfwKey = glfwKey;
                capturingEntry = null;
                init();
            }, Button.DEFAULT_NARRATION);
            this.capLabel = label;
            this.glfwKey = glfwKey;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g) {
            List<BoundEntry> all = NoctoKeybindRegistry.findAllBindingsForKey(glfwKey);
            List<BoundEntry> visible = filteredBindingsForKey(glfwKey);
            int bindCount = visible.size();
            boolean conflict = hasExactConflict(glfwKey, all) && bindCount > 0;
            boolean selected = (glfwKey == selectedGlfwKey);
            int bg = bindCount == 0
                    ? KEY_FREE_BG
                    : (conflict ? KEY_CONFLICT_BG : (bindCount == 1 ? KEY_ONE_BG : KEY_MULTI_BG));
            int edge = selected
                    ? KEY_SELECTED_EDGE
                    : (conflict ? KEY_CONFLICT_EDGE : (this.isHovered() ? TEXT_MAIN : KEY_EDGE));

            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();

            g.fill(x, y, x + w, y + h, edge);
            g.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);

            int textW = font.width(capLabel);
            g.text(font, Component.literal(capLabel), x + (w - textW) / 2, y + (h - 8) / 2, TEXT_MAIN, false);

            if (conflict) {
                g.text(font, Component.literal("!"), x + w - 6, y + 1, TEXT_CONFLICT, false);
            } else if (bindCount > 1) {
                String badge = String.valueOf(bindCount);
                g.text(font, Component.literal(badge), x + w - font.width(badge) - 2, y + 1, TEXT_WARN, false);
            }
        }
    }

    private static List<List<KeySpec>> buildFull100Layout() {
        List<List<KeySpec>> rows = new ArrayList<>();
        int menuKey = InputConstants.getKey("key.keyboard.menu").getValue();
        int kpDivideKey = InputConstants.getKey("key.keyboard.keypad.divide").getValue();
        int kpSubtractKey = InputConstants.getKey("key.keyboard.keypad.subtract").getValue();
        int kpDecimalKey = InputConstants.getKey("key.keyboard.keypad.decimal").getValue();
        int leftWinKey = InputConstants.getKey("key.keyboard.left.win").getValue();
        int rightWinKey = InputConstants.getKey("key.keyboard.right.win").getValue();

        // Ряд 0: Функциональный ряд (ESC, F1-F12, PrtSc, ScrLk, Pause)
        rows.add(List.of(
                new KeySpec("Esc", InputConstants.KEY_ESCAPE, 1f),
                new KeySpec("", -1, 1f),
                new KeySpec("F1", InputConstants.KEY_F1, 1f),
                new KeySpec("F2", InputConstants.KEY_F2, 1f),
                new KeySpec("F3", InputConstants.KEY_F3, 1f),
                new KeySpec("F4", InputConstants.KEY_F4, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("F5", InputConstants.KEY_F5, 1f),
                new KeySpec("F6", InputConstants.KEY_F6, 1f),
                new KeySpec("F7", InputConstants.KEY_F7, 1f),
                new KeySpec("F8", InputConstants.KEY_F8, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("F9", InputConstants.KEY_F9, 1f),
                new KeySpec("F10", InputConstants.KEY_F10, 1f),
                new KeySpec("F11", InputConstants.KEY_F11, 1f),
                new KeySpec("F12", InputConstants.KEY_F12, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("Prt", InputConstants.KEY_PRINTSCREEN, 1f),
                new KeySpec("Scr", InputConstants.KEY_SCROLLLOCK, 1f),
                new KeySpec("Pau", InputConstants.KEY_PAUSE, 1f)
        ));

        // Ряд 1: Цифры + Nav (Ins/Home/PgUp) + Numpad (Num / * -)
        rows.add(List.of(
                new KeySpec("`", InputConstants.KEY_GRAVE, 1f),
                new KeySpec("1", InputConstants.KEY_1, 1f),
                new KeySpec("2", InputConstants.KEY_2, 1f),
                new KeySpec("3", InputConstants.KEY_3, 1f),
                new KeySpec("4", InputConstants.KEY_4, 1f),
                new KeySpec("5", InputConstants.KEY_5, 1f),
                new KeySpec("6", InputConstants.KEY_6, 1f),
                new KeySpec("7", InputConstants.KEY_7, 1f),
                new KeySpec("8", InputConstants.KEY_8, 1f),
                new KeySpec("9", InputConstants.KEY_9, 1f),
                new KeySpec("0", InputConstants.KEY_0, 1f),
                new KeySpec("-", InputConstants.KEY_MINUS, 1f),
                new KeySpec("=", InputConstants.KEY_EQUALS, 1f),
                new KeySpec("Bksp", InputConstants.KEY_BACKSPACE, 2f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("Ins", InputConstants.KEY_INSERT, 1f),
                new KeySpec("Hm", InputConstants.KEY_HOME, 1f),
                new KeySpec("PU", InputConstants.KEY_PAGEUP, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("Num", InputConstants.KEY_NUMLOCK, 1f),
                new KeySpec("/", kpDivideKey, 1f),
                new KeySpec("*", InputConstants.KEY_MULTIPLY, 1f),
                new KeySpec("-", kpSubtractKey, 1f)
        ));

        // Ряд 2: QWERTY + Nav (Del/End/PgDn) + Numpad (7 8 9 +)
        rows.add(List.of(
                new KeySpec("Tab", InputConstants.KEY_TAB, 1.5f),
                new KeySpec("Q", InputConstants.KEY_Q, 1f),
                new KeySpec("W", InputConstants.KEY_W, 1f),
                new KeySpec("E", InputConstants.KEY_E, 1f),
                new KeySpec("R", InputConstants.KEY_R, 1f),
                new KeySpec("T", InputConstants.KEY_T, 1f),
                new KeySpec("Y", InputConstants.KEY_Y, 1f),
                new KeySpec("U", InputConstants.KEY_U, 1f),
                new KeySpec("I", InputConstants.KEY_I, 1f),
                new KeySpec("O", InputConstants.KEY_O, 1f),
                new KeySpec("P", InputConstants.KEY_P, 1f),
                new KeySpec("[", InputConstants.KEY_LBRACKET, 1f),
                new KeySpec("]", InputConstants.KEY_RBRACKET, 1f),
                new KeySpec("\\", InputConstants.KEY_BACKSLASH, 1.5f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("Del", InputConstants.KEY_DELETE, 1f),
                new KeySpec("End", InputConstants.KEY_END, 1f),
                new KeySpec("PD", InputConstants.KEY_PAGEDOWN, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("7", InputConstants.KEY_NUMPAD7, 1f),
                new KeySpec("8", InputConstants.KEY_NUMPAD8, 1f),
                new KeySpec("9", InputConstants.KEY_NUMPAD9, 1f),
                new KeySpec("+", InputConstants.KEY_ADD, 1f)
        ));

        // Ряд 3: ASDF + Numpad (4 5 6)
        rows.add(List.of(
                new KeySpec("Caps", InputConstants.KEY_CAPSLOCK, 1.75f),
                new KeySpec("A", InputConstants.KEY_A, 1f),
                new KeySpec("S", InputConstants.KEY_S, 1f),
                new KeySpec("D", InputConstants.KEY_D, 1f),
                new KeySpec("F", InputConstants.KEY_F, 1f),
                new KeySpec("G", InputConstants.KEY_G, 1f),
                new KeySpec("H", InputConstants.KEY_H, 1f),
                new KeySpec("J", InputConstants.KEY_J, 1f),
                new KeySpec("K", InputConstants.KEY_K, 1f),
                new KeySpec("L", InputConstants.KEY_L, 1f),
                new KeySpec(";", InputConstants.KEY_SEMICOLON, 1f),
                new KeySpec("'", InputConstants.KEY_APOSTROPHE, 1f),
                new KeySpec("Enter", InputConstants.KEY_RETURN, 2.25f),
                new KeySpec("", -1, 4.0f),
                new KeySpec("4", InputConstants.KEY_NUMPAD4, 1f),
                new KeySpec("5", InputConstants.KEY_NUMPAD5, 1f),
                new KeySpec("6", InputConstants.KEY_NUMPAD6, 1f),
                new KeySpec("+", InputConstants.KEY_ADD, 1f)
        ));

        // Ряд 4: ZXCV + стрелка вверх + Numpad (1 2 3 Ent)
        rows.add(List.of(
                new KeySpec("LShift", InputConstants.KEY_LSHIFT, 2.25f),
                new KeySpec("Z", InputConstants.KEY_Z, 1f),
                new KeySpec("X", InputConstants.KEY_X, 1f),
                new KeySpec("C", InputConstants.KEY_C, 1f),
                new KeySpec("V", InputConstants.KEY_V, 1f),
                new KeySpec("B", InputConstants.KEY_B, 1f),
                new KeySpec("N", InputConstants.KEY_N, 1f),
                new KeySpec("M", InputConstants.KEY_M, 1f),
                new KeySpec(",", InputConstants.KEY_COMMA, 1f),
                new KeySpec(".", InputConstants.KEY_PERIOD, 1f),
                new KeySpec("/", InputConstants.KEY_SLASH, 1f),
                new KeySpec("RShift", InputConstants.KEY_RSHIFT, 2.75f),
                new KeySpec("", -1, 1.5f),
                new KeySpec("↑", InputConstants.KEY_UP, 1f),
                new KeySpec("", -1, 1.5f),
                new KeySpec("1", InputConstants.KEY_NUMPAD1, 1f),
                new KeySpec("2", InputConstants.KEY_NUMPAD2, 1f),
                new KeySpec("3", InputConstants.KEY_NUMPAD3, 1f),
                new KeySpec("Ent", InputConstants.KEY_NUMPADENTER, 1f)
        ));

        // Ряд 5: Нижний ряд (Ctrl/Win/Alt/Space/Alt/Menu/Ctrl + стрелки ←↓→ + Numpad 0 . Ent)
        rows.add(List.of(
                new KeySpec("LCtrl", InputConstants.KEY_LCONTROL, 1.25f),
                new KeySpec("Win", leftWinKey, 1.25f),
                new KeySpec("LAlt", InputConstants.KEY_LALT, 1.25f),
                new KeySpec("Space", InputConstants.KEY_SPACE, 6.25f),
                new KeySpec("RAlt", InputConstants.KEY_RALT, 1.25f),
                new KeySpec("Win", rightWinKey, 1.25f),
                new KeySpec("Menu", menuKey, 1.25f),
                new KeySpec("RCtrl", InputConstants.KEY_RCONTROL, 1.25f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("←", InputConstants.KEY_LEFT, 1f),
                new KeySpec("↓", InputConstants.KEY_DOWN, 1f),
                new KeySpec("→", InputConstants.KEY_RIGHT, 1f),
                new KeySpec("", -1, 0.5f),
                new KeySpec("0", InputConstants.KEY_NUMPAD0, 2f),
                new KeySpec(".", kpDecimalKey, 1f),
                new KeySpec("Ent", InputConstants.KEY_NUMPADENTER, 1f)
        ));

        return rows;
    }
}
