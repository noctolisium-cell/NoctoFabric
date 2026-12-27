package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.client.NoctoClientState;
import com.noctolisium.noctofabric.api.client.NoctoHudConfig;
import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

/**
 * Встроенный клиентский HUD-виджет отряда из 4 героев для Minecraft 26.4.1 (HudElementRegistry + GuiGraphicsExtractor).
 * Отображает 4 слота: имя героя, класс, полосы HP и энергии, подсветку активного героя,
 * КД свапа и актуальные подсказки клавиш из NoctoKeybindRegistry (по умолчанию Alt+1..4).
 * Сторонние UI-моды могут отключить этот виджет одной строкой: NoctoHudConfig.suppressPartyHudByMod("my_mod").
 */
public final class NoctoPartyHudOverlay {
    private static final int CARD_W = 124;
    private static final int CARD_H = 30;
    private static final int CARD_GAP = 4;
    private static final int MARGIN = 10;

    private static final int BG_INACTIVE = 0xA80D131D;
    private static final int BG_ACTIVE = 0xCC132336;
    private static final int BG_EMPTY = 0x700B1018;
    private static final int BORDER_INACTIVE = 0xFF28384C;
    private static final int BORDER_ACTIVE = 0xFF38BDF8;
    private static final int BAR_BG = 0xFF1A2230;
    private static final int HP_HIGH = 0xFF22C55E;
    private static final int HP_MID = 0xFFF59E0B;
    private static final int HP_LOW = 0xFFEF4444;
    private static final int ENERGY_COLOR = 0xFF38BDF8;
    private static final int ENERGY_FULL = 0xFFA855F7;
    private static final int CD_VEIL = 0x88060A10;

    private NoctoPartyHudOverlay() {}

    public static void render(GuiGraphicsExtractor g) {
        if (!NoctoHudConfig.shouldRenderBuiltinPartyHud()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null || mc.level == null) {
            return;
        }

        PartyState party = NoctoClientState.getLocalParty();
        if (party == null) {
            return;
        }

        List<HeroSlotData> slots = party.allSlots();
        boolean showEmpty = NoctoHudConfig.isShowEmptySlots();
        boolean anyHero = false;
        for (HeroSlotData s : slots) {
            if (!s.isEmpty()) {
                anyHero = true;
                break;
            }
        }
        if (!anyHero && !showEmpty) {
            return;
        }

        Font font = mc.font;
        int screenW = g.guiWidth();
        int screenH = g.guiHeight();
        int totalH = PartyState.MAX_SLOTS * CARD_H + (PartyState.MAX_SLOTS - 1) * CARD_GAP;

        int baseX;
        int baseY;
        switch (NoctoHudConfig.partyHudAnchor()) {
            case LEFT_CENTER -> {
                baseX = MARGIN;
                baseY = (screenH - totalH) / 2;
            }
            case TOP_LEFT -> {
                baseX = MARGIN;
                baseY = MARGIN;
            }
            case TOP_RIGHT -> {
                baseX = screenW - CARD_W - MARGIN;
                baseY = MARGIN;
            }
            case RIGHT_CENTER -> {
                baseX = screenW - CARD_W - MARGIN;
                baseY = (screenH - totalH) / 2;
            }
            default -> {
                baseX = screenW - CARD_W - MARGIN;
                baseY = (screenH - totalH) / 2;
            }
        }
        baseX = Math.clamp(baseX + NoctoHudConfig.offsetX(), 2, Math.max(2, screenW - CARD_W - 2));
        baseY = Math.clamp(baseY + NoctoHudConfig.offsetY(), 2, Math.max(2, screenH - totalH - 2));

        int activeIdx = party.activeSlotIndex();
        int globalCd = party.globalSwapCooldownTicks();
        boolean showKeyHints = NoctoHudConfig.isShowKeyHints();

        int y = baseY;
        for (int i = 0; i < Math.min(PartyState.MAX_SLOTS, slots.size()); i++) {
            HeroSlotData slot = slots.get(i);
            if (slot.isEmpty() && !showEmpty) {
                continue;
            }

            boolean isActive = (i == activeIdx) && !slot.isEmpty();
            int bg = slot.isEmpty() ? BG_EMPTY : (isActive ? BG_ACTIVE : BG_INACTIVE);
            int border = isActive ? BORDER_ACTIVE : BORDER_INACTIVE;

            // Карточка слота
            g.fill(baseX, y, baseX + CARD_W, y + CARD_H, bg);
            g.fill(baseX, y, baseX + CARD_W, y + 1, border);
            g.fill(baseX, y + CARD_H - 1, baseX + CARD_W, y + CARD_H, border);
            g.fill(baseX, y, baseX + (isActive ? 3 : 1), y + CARD_H, border);
            g.fill(baseX + CARD_W - 1, y, baseX + CARD_W, y + CARD_H, border);

            // Подсказка горячей клавиши (например Alt+1)
            String keyBadge = showKeyHints
                    ? NoctoKeybindRegistry.formatBindLabel("nocto.hero_swap_" + (i + 1), "Alt+" + (i + 1))
                    : "";
            int badgeW = keyBadge.isEmpty() ? 0 : font.width(keyBadge) + 6;

            if (slot.isEmpty()) {
                g.text(font, Component.literal("Слот #" + (i + 1) + " <пусто>"), baseX + 6, y + 11, 0xFF64748B, false);
                if (!keyBadge.isEmpty()) {
                    drawKeyBadge(g, font, keyBadge, baseX + CARD_W - badgeW - 3, y + 4);
                }
                y += CARD_H + CARD_GAP;
                continue;
            }

            // Имя героя (и маркер активного слота)
            String prefix = isActive ? "▶ " : "";
            String title = prefix + slot.displayName();
            int maxTitleW = CARD_W - badgeW - 12;
            while (title.length() > 3 && font.width(title) > maxTitleW) {
                title = title.substring(0, title.length() - 2) + "…";
            }
            int titleColor = !slot.alive() ? 0xFF94A3B8 : (isActive ? 0xFFF8FAFC : 0xFFCBD5E1);
            g.text(font, Component.literal(title), baseX + 6, y + 4, titleColor, false);

            if (!keyBadge.isEmpty()) {
                drawKeyBadge(g, font, keyBadge, baseX + CARD_W - badgeW - 3, y + 3);
            }

            // Полоса HP
            int barX = baseX + 6;
            int barW = CARD_W - 12;
            int hpY = y + 16;
            float hpPct = slot.maxHp() > 0f ? Math.clamp(slot.currentHp() / slot.maxHp(), 0f, 1f) : 0f;
            int hpColor = !slot.alive() ? 0xFF475569 : (hpPct > 0.5f ? HP_HIGH : (hpPct > 0.25f ? HP_MID : HP_LOW));

            g.fill(barX, hpY, barX + barW, hpY + 4, BAR_BG);
            int hpFill = Math.round(barW * hpPct);
            if (hpFill > 0) {
                g.fill(barX, hpY, barX + hpFill, hpY + 4, hpColor);
            }

            // Полоса энергии
            int enY = y + 22;
            float enPct = slot.maxEnergy() > 0f ? Math.clamp(slot.energy() / slot.maxEnergy(), 0f, 1f) : 0f;
            int enColor = enPct >= 0.999f ? ENERGY_FULL : ENERGY_COLOR;

            g.fill(barX, enY, barX + barW, enY + 3, BAR_BG);
            int enFill = Math.round(barW * enPct);
            if (enFill > 0) {
                g.fill(barX, enY, barX + enFill, enY + 3, enColor);
            }

            // Оверлей КД свапа или DEAD
            int effectiveCd = Math.max(globalCd, slot.swapCooldownTicks());
            if (!slot.alive()) {
                g.fill(baseX + 1, y + 1, baseX + CARD_W - 1, y + CARD_H - 1, CD_VEIL);
                String dead = "DEAD";
                g.text(font, Component.literal(dead), baseX + (CARD_W - font.width(dead)) / 2, y + 11, 0xFFEF4444, false);
            } else if (!isActive && effectiveCd > 0) {
                g.fill(baseX + 1, y + 1, baseX + CARD_W - 1, y + CARD_H - 1, CD_VEIL);
                String cdText = String.format(Locale.ROOT, "%.1fs", effectiveCd / 20.0f);
                g.text(font, Component.literal(cdText), baseX + (CARD_W - font.width(cdText)) / 2, y + 11, 0xFFFBBF24, false);
            }

            y += CARD_H + CARD_GAP;
        }
    }

    private static void drawKeyBadge(GuiGraphicsExtractor g, Font font, String text, int x, int y) {
        int w = font.width(text) + 6;
        g.fill(x, y, x + w, y + 10, 0xCC1E293B);
        g.fill(x, y, x + w, y + 1, 0xFF475569);
        g.fill(x, y + 9, x + w, y + 10, 0xFF475569);
        g.text(font, Component.literal(text), x + 3, y + 1, 0xFF38BDF8, false);
    }
}
