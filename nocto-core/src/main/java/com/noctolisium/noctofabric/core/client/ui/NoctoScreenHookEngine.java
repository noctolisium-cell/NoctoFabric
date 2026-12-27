package com.noctolisium.noctofabric.core.client.ui;

import com.noctolisium.noctofabric.api.ui.NoctoScreenRegistry;
import com.noctolisium.noctofabric.api.ui.ScreenButtonModifier;
import com.noctolisium.noctofabric.api.ui.ScreenButtonSpec;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.layouts.GridLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Исполнительный движок системы кастомизации экранов и кнопок NoctoFabric.
 * Применяет зарегистрированные через NoctoScreenRegistry кнопки (в GridLayout и по якорям экрана)
 * и модификаторы существующих кнопок (скрытие / переименование).
 */
public final class NoctoScreenHookEngine {
    private NoctoScreenHookEngine() {}

    public record GridButtonEntry(int afterIndex, Button button) {}

    /**
     * Вызывается из OptionsScreenMixin сразу после добавления элемента #index в GridLayout.RowHelper.
     */
    public static void injectGridButtons(GridLayout.RowHelper rowHelper, Screen screen, int afterIndex) {
        String screenClass = screen.getClass().getName();
        List<ScreenButtonSpec> specs = NoctoScreenRegistry.gridButtonsFor(screenClass, afterIndex);
        if (specs.isEmpty()) {
            return;
        }
        for (ScreenButtonSpec spec : specs) {
            rowHelper.addChild(createButton(spec, screen, 0, 0));
        }
    }

    /**
     * Создаёт все зарегистрированные для сетки экрана кнопки (NoctoFabric + контент-моды) без дубликатов.
     */
    public static List<GridButtonEntry> buildGridButtons(Screen screen) {
        String screenClass = screen.getClass().getName();
        List<ScreenButtonSpec> specs = NoctoScreenRegistry.allGridButtonsFor(screenClass);
        if (specs.isEmpty()) {
            return List.of();
        }
        List<GridButtonEntry> out = new ArrayList<>(specs.size());
        for (ScreenButtonSpec spec : specs) {
            out.add(new GridButtonEntry(spec.gridAfterIndex(), createButton(spec, screen, 0, 0)));
        }
        return out;
    }

    /**
     * Создаёт якорные кнопки (TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, ABSOLUTE) для текущего экрана.
     */
    public static List<Button> buildAnchoredButtons(Screen screen) {
        String screenClass = screen.getClass().getName();
        List<ScreenButtonSpec> specs = NoctoScreenRegistry.anchoredButtonsFor(screenClass);
        if (specs.isEmpty()) {
            return List.of();
        }
        List<Button> out = new ArrayList<>(specs.size());
        for (ScreenButtonSpec spec : specs) {
            int[] pos = resolveAnchorPosition(spec, screen.width, screen.height);
            out.add(createButton(spec, screen, pos[0], pos[1]));
        }
        return out;
    }

    /**
     * Пересчитывает позиции якорных кнопок при ресайзе окна / repositionElements().
     */
    public static void repositionAnchoredButtons(Screen screen, List<Button> buttons) {
        if (buttons == null || buttons.isEmpty()) return;
        String screenClass = screen.getClass().getName();
        List<ScreenButtonSpec> specs = NoctoScreenRegistry.anchoredButtonsFor(screenClass);
        int n = Math.min(buttons.size(), specs.size());
        for (int i = 0; i < n; i++) {
            int[] pos = resolveAnchorPosition(specs.get(i), screen.width, screen.height);
            buttons.get(i).setPosition(pos[0], pos[1]);
        }
    }

    /**
     * Применяет модификаторы (скрытие / переименование) к уже добавленным виджетам экрана.
     */
    public static void applyModifiers(Screen screen) {
        String screenClass = screen.getClass().getName();
        List<ScreenButtonModifier> mods = NoctoScreenRegistry.modifiersFor(screenClass);
        if (mods.isEmpty()) {
            return;
        }
        for (GuiEventListener child : screen.children()) {
            if (!(child instanceof AbstractWidget widget)) continue;
            String label = widget.getMessage().getString();
            String labelLower = label.toLowerCase(Locale.ROOT);
            for (ScreenButtonModifier mod : mods) {
                if (!mod.matchTextContains().isEmpty()
                        && !labelLower.contains(mod.matchTextContains().toLowerCase(Locale.ROOT))) {
                    continue;
                }
                if (mod.hide()) {
                    hideWidget(widget);
                } else if (!mod.newLabel().isEmpty()) {
                    widget.setMessage(Component.literal(mod.newLabel()));
                }
            }
        }
    }

    private static void hideWidget(AbstractWidget widget) {
        widget.active = false;
        widget.setPosition(-10000, -10000);
        try {
            java.lang.reflect.Field f = AbstractWidget.class.getDeclaredField("visible");
            f.setAccessible(true);
            f.setBoolean(widget, false);
        } catch (Throwable ignored) {
        }
    }

    private static Button createButton(ScreenButtonSpec spec, Screen screen, int x, int y) {
        String text = spec.labelSupplier().get();
        return Button.builder(
                Component.literal(text == null ? spec.id() : text),
                b -> spec.onClick().accept(screen)
        ).bounds(x, y, spec.width(), spec.height()).build();
    }

    private static int[] resolveAnchorPosition(ScreenButtonSpec spec, int screenW, int screenH) {
        int x;
        int y;
        switch (spec.anchor()) {
            case TOP_LEFT -> {
                x = spec.offsetX();
                y = spec.offsetY();
            }
            case TOP_RIGHT -> {
                x = Math.max(2, screenW - spec.width() - spec.offsetX());
                y = spec.offsetY();
            }
            case BOTTOM_LEFT -> {
                x = spec.offsetX();
                y = Math.max(2, screenH - spec.height() - spec.offsetY());
            }
            case BOTTOM_RIGHT -> {
                x = Math.max(2, screenW - spec.width() - spec.offsetX());
                y = Math.max(2, screenH - spec.height() - spec.offsetY());
            }
            default -> {
                x = spec.offsetX();
                y = spec.offsetY();
            }
        }
        return new int[]{x, y};
    }
}
