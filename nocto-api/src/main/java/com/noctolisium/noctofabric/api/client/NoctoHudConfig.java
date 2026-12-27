package com.noctolisium.noctofabric.api.client;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Публичная конфигурация встроенного клиентского HUD-виджета отряда из 4 героев (NoctoPartyHudOverlay).
 * Позволяет игрокам настраивать позицию/видимость виджета, а сторонним UI-модам — программно
 * отключать встроенный HUD через {@link #suppressPartyHudByMod(String)}, не затирая конфиг игрока.
 */
public final class NoctoHudConfig {
    public enum HudAnchor {
        RIGHT_CENTER,
        LEFT_CENTER,
        TOP_RIGHT,
        TOP_LEFT
    }

    private static volatile boolean partyHudEnabled = true;
    private static volatile HudAnchor partyHudAnchor = HudAnchor.RIGHT_CENTER;
    private static volatile boolean showEmptySlots = false;
    private static volatile boolean showKeyHints = true;
    private static volatile int offsetX = 0;
    private static volatile int offsetY = 0;

    private static final Set<String> SUPPRESSED_BY_MODS = ConcurrentHashMap.newKeySet();

    private NoctoHudConfig() {}

    /**
     * Итоговый флаг рендера встроенного HUD отряда: true, только если включён пользователем
     * и не подавлен ни одним сторонним UI-модом.
     */
    public static boolean shouldRenderBuiltinPartyHud() {
        return partyHudEnabled && SUPPRESSED_BY_MODS.isEmpty();
    }

    /**
     * Вызывается сторонним UI/HUD-модом при инициализации, чтобы заменить встроенный виджет отряда своим.
     */
    public static void suppressPartyHudByMod(String modId) {
        if (modId != null && !modId.isBlank()) {
            SUPPRESSED_BY_MODS.add(modId.trim().toLowerCase());
        }
    }

    public static void releasePartyHudSuppression(String modId) {
        if (modId != null) {
            SUPPRESSED_BY_MODS.remove(modId.trim().toLowerCase());
        }
    }

    public static Set<String> suppressedByMods() {
        return Collections.unmodifiableSet(SUPPRESSED_BY_MODS);
    }

    public static boolean isPartyHudEnabled() { return partyHudEnabled; }
    public static void setPartyHudEnabled(boolean enabled) { partyHudEnabled = enabled; }

    public static HudAnchor partyHudAnchor() { return partyHudAnchor; }
    public static void setPartyHudAnchor(HudAnchor anchor) {
        if (anchor != null) {
            partyHudAnchor = anchor;
        }
    }

    public static boolean isShowEmptySlots() { return showEmptySlots; }
    public static void setShowEmptySlots(boolean show) { showEmptySlots = show; }

    public static boolean isShowKeyHints() { return showKeyHints; }
    public static void setShowKeyHints(boolean show) { showKeyHints = show; }

    public static int offsetX() { return offsetX; }
    public static void setOffsetX(int x) { offsetX = Math.clamp(x, -1000, 1000); }

    public static int offsetY() { return offsetY; }
    public static void setOffsetY(int y) { offsetY = Math.clamp(y, -1000, 1000); }
}
