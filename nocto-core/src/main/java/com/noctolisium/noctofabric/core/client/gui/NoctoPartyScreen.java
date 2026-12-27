package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.client.NoctoClientState;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.PartyEvents;
import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.core.client.input.NoctoKeybindRegistry;
import com.noctolisium.noctofabric.core.party.NoctoPartyEngine;
import com.noctolisium.noctofabric.core.party.NoctoPartyNet;
import com.noctolisium.noctofabricapi.networking.NoctoClientNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Клиентский экран управления отрядом из 4 героев (NoctoPartyScreen):
 * - отображает 4 карточки героев (имя, класс, HP, энергия, активный статус, горячая клавиша);
 * - позволяет кликом выбрать активного героя или переставить героев между слотами (← / →);
 * - поддерживает серверный пакет PartyReorderC2S, локальный IntegratedServer и автономный клиент.
 */
public final class NoctoPartyScreen extends Screen {
    private static final int BG_DIM = 0xC0080C12;
    private static final int PANEL_BG = 0xEB0F1722;
    private static final int PANEL_BORDER = 0xFF283A4E;
    private static final int CARD_BG = 0xFF151F2E;
    private static final int CARD_ACTIVE_BG = 0xFF162C42;
    private static final int CARD_BORDER = 0xFF334155;
    private static final int CARD_ACTIVE_BORDER = 0xFF38BDF8;
    private static final int TEXT_MAIN = 0xFFE2E8F0;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final int TEXT_ACCENT = 0xFF38BDF8;
    private static final int TEXT_OK = 0xFF4ADE80;
    private static final int TEXT_DEAD = 0xFFF87171;

    private final Screen parent;
    private String statusText = "Используйте ← / → для перестановки слотов или «Выбрать» для переключения героя";

    public NoctoPartyScreen(Screen parent) {
        super(Component.literal("Отряд (4 героя) — NoctoFabric"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(new NoctoPartyScreen(parent));
        }
    }

    @Override
    protected void init() {
        clearWidgets();

        int panelW = Math.min(540, this.width - 24);
        int panelX = (this.width - panelW) / 2;
        int gap = 8;
        int cardW = (panelW - gap * 3) / 4;
        int cardTop = 44;
        int cardH = 136;

        PartyState state = NoctoClientState.getLocalParty();
        List<HeroSlotData> slots = state != null ? state.allSlots() : List.of();
        int activeIdx = state != null ? state.activeSlotIndex() : 0;

        for (int i = 0; i < PartyState.MAX_SLOTS; i++) {
            final int slotIdx = i;
            HeroSlotData slot = i < slots.size() ? slots.get(i) : HeroSlotData.empty(i);
            int cardX = panelX + i * (cardW + gap);

            // Кнопка активации героя
            int selectY = cardTop + cardH - 46;
            boolean isActive = (i == activeIdx) && !slot.isEmpty();
            Button selectBtn = Button.builder(
                    Component.literal(isActive ? "Активен" : "Выбрать"),
                    b -> {
                        requestSwap(slotIdx);
                        this.statusText = "Запрошено переключение на слот #" + (slotIdx + 1);
                        this.init();
                    }
            ).bounds(cardX + 6, selectY, cardW - 12, 18).build();
            selectBtn.active = !slot.isEmpty() && slot.alive() && !isActive;
            addRenderableWidget(selectBtn);

            // Кнопки перестановки ← и →
            int moveY = cardTop + cardH - 24;
            int halfW = (cardW - 16) / 2;

            Button leftBtn = Button.builder(
                    Component.literal("←"),
                    b -> {
                        requestReorder(slotIdx, slotIdx - 1);
                        this.statusText = "Слоты #" + (slotIdx + 1) + " и #" + slotIdx + " поменялись местами";
                        this.init();
                    }
            ).bounds(cardX + 6, moveY, halfW, 18).build();
            leftBtn.active = (slotIdx > 0);
            addRenderableWidget(leftBtn);

            Button rightBtn = Button.builder(
                    Component.literal("→"),
                    b -> {
                        requestReorder(slotIdx, slotIdx + 1);
                        this.statusText = "Слоты #" + (slotIdx + 1) + " и #" + (slotIdx + 2) + " поменялись местами";
                        this.init();
                    }
            ).bounds(cardX + 10 + halfW, moveY, halfW, 18).build();
            rightBtn.active = (slotIdx < PartyState.MAX_SLOTS - 1);
            addRenderableWidget(rightBtn);
        }

        // Нижняя панель
        int footerY = this.height - 30;
        int btnW = (panelW - 8) / 2;

        addRenderableWidget(Button.builder(
                Component.literal("Настроить клавиши (Клавиатура 100%)"),
                b -> NoctoKeyboardScreen.open(this)
        ).bounds(panelX, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Закрыть"),
                b -> onClose()
        ).bounds(panelX + btnW + 8, footerY, btnW, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, BG_DIM);

        int panelW = Math.min(540, this.width - 24);
        int panelX = (this.width - panelW) / 2;
        int gap = 8;
        int cardW = (panelW - gap * 3) / 4;
        int cardTop = 44;
        int cardH = 136;

        g.fill(panelX - 10, 12, panelX + panelW + 10, this.height - 8, PANEL_BORDER);
        g.fill(panelX - 9, 13, panelX + panelW + 9, this.height - 9, PANEL_BG);

        String title = "NoctoFabric — Управление отрядом (4 героя)";
        g.text(this.font, Component.literal(title), (this.width - this.font.width(title)) / 2, 22, TEXT_ACCENT, false);

        PartyState state = NoctoClientState.getLocalParty();
        List<HeroSlotData> slots = state != null ? state.allSlots() : List.of();
        int activeIdx = state != null ? state.activeSlotIndex() : 0;

        for (int i = 0; i < PartyState.MAX_SLOTS; i++) {
            HeroSlotData slot = i < slots.size() ? slots.get(i) : HeroSlotData.empty(i);
            int x = panelX + i * (cardW + gap);
            boolean isActive = (i == activeIdx) && !slot.isEmpty();

            int border = isActive ? CARD_ACTIVE_BORDER : CARD_BORDER;
            int bg = isActive ? CARD_ACTIVE_BG : CARD_BG;

            g.fill(x, cardTop, x + cardW, cardTop + cardH, border);
            g.fill(x + 1, cardTop + 1, x + cardW - 1, cardTop + cardH - 1, bg);

            // Заголовок слота и горячая клавиша
            String keyLabel = NoctoKeybindRegistry.formatBindLabel("nocto.hero_swap_" + (i + 1), "Alt+" + (i + 1));
            g.text(this.font, Component.literal("#" + (i + 1)), x + 6, cardTop + 6, isActive ? TEXT_ACCENT : TEXT_SUB, false);
            g.text(this.font, Component.literal(keyLabel), x + cardW - this.font.width(keyLabel) - 6, cardTop + 6, TEXT_ACCENT, false);

            if (slot.isEmpty()) {
                String empty = "<пусто>";
                g.text(this.font, Component.literal(empty), x + (cardW - this.font.width(empty)) / 2, cardTop + 42, TEXT_SUB, false);
                continue;
            }

            // Имя и класс героя
            String name = trimToWidth(slot.displayName(), cardW - 12);
            g.text(this.font, Component.literal(name), x + 6, cardTop + 22, slot.alive() ? TEXT_MAIN : TEXT_DEAD, false);

            String cls = trimToWidth("[" + slot.classId() + "]", cardW - 12);
            g.text(this.font, Component.literal(cls), x + 6, cardTop + 34, TEXT_SUB, false);

            // Полоса HP
            int barX = x + 6;
            int barW = cardW - 12;
            float hpPct = slot.maxHp() > 0f ? Math.clamp(slot.currentHp() / slot.maxHp(), 0f, 1f) : 0f;
            String hpTxt = String.format(Locale.ROOT, "HP %.0f/%.0f", slot.currentHp(), slot.maxHp());
            g.text(this.font, Component.literal(hpTxt), barX, cardTop + 48, slot.alive() ? TEXT_OK : TEXT_DEAD, false);
            g.fill(barX, cardTop + 59, barX + barW, cardTop + 63, 0xFF0B111A);
            g.fill(barX, cardTop + 59, barX + Math.round(barW * hpPct), cardTop + 63, slot.alive() ? 0xFF22C55E : 0xFFEF4444);

            // Полоса энергии
            float enPct = slot.maxEnergy() > 0f ? Math.clamp(slot.energy() / slot.maxEnergy(), 0f, 1f) : 0f;
            String enTxt = String.format(Locale.ROOT, "EN %.0f/%.0f", slot.energy(), slot.maxEnergy());
            g.text(this.font, Component.literal(enTxt), barX, cardTop + 68, TEXT_ACCENT, false);
            g.fill(barX, cardTop + 79, barX + barW, cardTop + 83, 0xFF0B111A);
            g.fill(barX, cardTop + 79, barX + Math.round(barW * enPct), cardTop + 83, enPct >= 0.999f ? 0xFFA855F7 : 0xFF38BDF8);
        }

        if (statusText != null && !statusText.isEmpty()) {
            g.text(this.font, Component.literal(statusText), panelX, this.height - 44, TEXT_OK, false);
        }

        super.extractRenderState(g);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private String trimToWidth(String text, int maxW) {
        if (text == null) return "";
        String s = text;
        while (s.length() > 3 && this.font.width(s) > maxW) {
            s = s.substring(0, s.length() - 2) + "…";
        }
        return s;
    }

    private static void requestSwap(int slotIdx) {
        if (NoctoClientNetworking.canSend(NoctoPartyNet.PartySwapC2S.TYPE)) {
            NoctoClientNetworking.send(new NoctoPartyNet.PartySwapC2S((byte) slotIdx));
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.getSingleplayerServer() != null && mc.player != null) {
            UUID uuid = mc.player.getUUID();
            mc.getSingleplayerServer().execute(() -> {
                var sp = mc.getSingleplayerServer().getPlayerList().getPlayer(uuid);
                if (sp != null) {
                    NoctoPartyEngine.swapToSlot(sp, slotIdx);
                }
            });
            return;
        }
        PartyState local = NoctoClientState.getLocalParty();
        if (local != null && !local.getSlot(slotIdx).isEmpty()) {
            local.setActiveSlotIndex(slotIdx);
            NoctoEventBus.CORE.post(new PartyEvents.PartySyncedClientEvent(local));
        }
    }

    private static void requestReorder(int slotA, int slotB) {
        if (slotA < 0 || slotA >= PartyState.MAX_SLOTS || slotB < 0 || slotB >= PartyState.MAX_SLOTS || slotA == slotB) {
            return;
        }
        if (NoctoClientNetworking.canSend(NoctoPartyNet.PartyReorderC2S.TYPE)) {
            NoctoClientNetworking.send(new NoctoPartyNet.PartyReorderC2S((byte) slotA, (byte) slotB));
        } else {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSingleplayerServer() != null && mc.player != null) {
                UUID uuid = mc.player.getUUID();
                mc.getSingleplayerServer().execute(() -> {
                    var sp = mc.getSingleplayerServer().getPlayerList().getPlayer(uuid);
                    if (sp != null) {
                        NoctoPartyEngine.reorderSlots(sp, slotA, slotB);
                    }
                });
            }
        }
        // Мгновенный локальный отклик UI до прихода PartySyncS2C
        PartyState local = NoctoClientState.getLocalParty();
        if (local != null) {
            HeroSlotData a = local.getSlot(slotA);
            HeroSlotData b = local.getSlot(slotB);
            local.setSlot(slotA, b.withSlotIndex(slotA));
            local.setSlot(slotB, a.withSlotIndex(slotB));
            if (local.activeSlotIndex() == slotA) {
                local.setActiveSlotIndex(slotB);
            } else if (local.activeSlotIndex() == slotB) {
                local.setActiveSlotIndex(slotA);
            }
            NoctoEventBus.CORE.post(new PartyEvents.PartySyncedClientEvent(local));
        }
    }
}
