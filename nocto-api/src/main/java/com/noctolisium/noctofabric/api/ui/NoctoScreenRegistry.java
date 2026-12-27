package com.noctolisium.noctofabric.api.ui;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Централизованный реестр кастомизации экранов и кнопок NoctoFabric.
 * Позволяет контент-модам добавлять кнопки в GridLayout (OptionsScreen и др.), прикреплять кнопки к углам экрана,
 * скрывать или переименовывать существующие кнопки Minecraft в 3–5 строк без написания Mixin.
 */
public final class NoctoScreenRegistry {
    private static final Map<String, ScreenButtonSpec> BUTTONS = new ConcurrentHashMap<>();
    private static final Map<String, ScreenButtonModifier> MODIFIERS = new ConcurrentHashMap<>();

    private NoctoScreenRegistry() {}

    public static void registerButton(ScreenButtonSpec spec) {
        if (spec != null) {
            BUTTONS.put(spec.id(), spec);
        }
    }

    public static void unregisterButton(String id) {
        if (id != null) {
            BUTTONS.remove(id);
        }
    }

    public static void registerModifier(ScreenButtonModifier modifier) {
        if (modifier != null) {
            MODIFIERS.put(modifier.id(), modifier);
        }
    }

    public static void unregisterModifier(String id) {
        if (id != null) {
            MODIFIERS.remove(id);
        }
    }

    public static List<ScreenButtonSpec> gridButtonsFor(String screenClassName, int afterIndex) {
        if (BUTTONS.isEmpty()) return List.of();
        List<ScreenButtonSpec> out = new ArrayList<>();
        for (ScreenButtonSpec spec : BUTTONS.values()) {
            if (spec.anchor() == ScreenButtonAnchor.GRID_AFTER_INDEX
                    && spec.gridAfterIndex() == afterIndex
                    && spec.matchesScreen(screenClassName)
                    && spec.visibleWhen().getAsBoolean()) {
                out.add(spec);
            }
        }
        out.sort(Comparator.comparingInt(ScreenButtonSpec::priority));
        return out;
    }

    public static List<ScreenButtonSpec> allGridButtonsFor(String screenClassName) {
        if (BUTTONS.isEmpty()) return List.of();
        List<ScreenButtonSpec> out = new ArrayList<>();
        for (ScreenButtonSpec spec : BUTTONS.values()) {
            if (spec.anchor() == ScreenButtonAnchor.GRID_AFTER_INDEX
                    && spec.matchesScreen(screenClassName)
                    && spec.visibleWhen().getAsBoolean()) {
                out.add(spec);
            }
        }
        out.sort(Comparator.comparingInt(ScreenButtonSpec::gridAfterIndex)
                .thenComparingInt(ScreenButtonSpec::priority));
        return out;
    }

    public static List<ScreenButtonSpec> anchoredButtonsFor(String screenClassName) {
        if (BUTTONS.isEmpty()) return List.of();
        List<ScreenButtonSpec> out = new ArrayList<>();
        for (ScreenButtonSpec spec : BUTTONS.values()) {
            if (spec.anchor() != ScreenButtonAnchor.GRID_AFTER_INDEX
                    && spec.matchesScreen(screenClassName)
                    && spec.visibleWhen().getAsBoolean()) {
                out.add(spec);
            }
        }
        out.sort(Comparator.comparingInt(ScreenButtonSpec::priority));
        return out;
    }

    public static List<ScreenButtonModifier> modifiersFor(String screenClassName) {
        if (MODIFIERS.isEmpty()) return List.of();
        List<ScreenButtonModifier> out = new ArrayList<>();
        for (ScreenButtonModifier mod : MODIFIERS.values()) {
            if (mod.matchesScreen(screenClassName)) {
                out.add(mod);
            }
        }
        out.sort(Comparator.comparingInt(ScreenButtonModifier::priority));
        return out;
    }
}
