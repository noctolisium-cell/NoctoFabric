package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.ui.NoctoScreenHookEngine;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;

/**
 * Перехватывает итоговую раскладку кнопок OptionsScreen после init() и repositionElements():
 * - Сохраняет все оригинальные ванильные кнопки (их клики и переходы работают нативно без изменений);
 * - Удаляет любые дубликаты кнопок ядра перед вставкой;
 * - Пересчитывает единую 2-колоночную сетку по центру экрана при открытии, ресайзе и возврате с подэкранов.
 */
@Mixin(OptionsScreen.class)
public abstract class OptionsScreenMixin extends Screen {

    @Unique
    private final List<NoctoScreenHookEngine.GridButtonEntry> nocto$gridEntries = new ArrayList<>();

    protected OptionsScreenMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void nocto$injectAndRelayoutOptions(CallbackInfo ci) {
        for (NoctoScreenHookEngine.GridButtonEntry old : this.nocto$gridEntries) {
            this.removeWidget(old.button());
        }
        this.nocto$gridEntries.clear();

        // Жёсткая зачистка любых дубликатов наших кнопок, если они уже попали в children()
        List<GuiEventListener> stale = new ArrayList<>();
        for (GuiEventListener child : this.children()) {
            if (child instanceof AbstractWidget w) {
                String txt = w.getMessage().getString();
                if (txt.equals("NoctoFabric...") || txt.startsWith("Моды (")) {
                    stale.add(w);
                }
            }
        }
        for (GuiEventListener s : stale) {
            this.removeWidget(s);
        }

        List<NoctoScreenHookEngine.GridButtonEntry> built = NoctoScreenHookEngine.buildGridButtons((Screen) (Object) this);
        for (NoctoScreenHookEngine.GridButtonEntry entry : built) {
            this.addRenderableWidget(entry.button());
            this.nocto$gridEntries.add(entry);
        }

        nocto$relayoutOptionsGrid();
    }

    @Inject(method = "repositionElements", at = @At("TAIL"), require = 0)
    private void nocto$relayoutOnResize(CallbackInfo ci) {
        nocto$relayoutOptionsGrid();
    }

    @Unique
    private void nocto$relayoutOptionsGrid() {
        if (this.nocto$gridEntries.isEmpty()) {
            return;
        }

        Set<AbstractWidget> ownButtons = java.util.Collections.newSetFromMap(new IdentityHashMap<>());
        for (NoctoScreenHookEngine.GridButtonEntry entry : this.nocto$gridEntries) {
            ownButtons.add(entry.button());
        }

        List<AbstractWidget> vanillaBodyButtons = new ArrayList<>();
        int footerTopY = this.height - 32;

        for (GuiEventListener child : this.children()) {
            if (!(child instanceof AbstractWidget widget)) {
                continue;
            }
            if (ownButtons.contains(widget)) {
                continue;
            }
            String txt = widget.getMessage().getString();
            if (txt.equals("NoctoFabric...") || txt.startsWith("Моды (")) {
                continue;
            }
            if (widget.getY() >= this.height - 40) {
                footerTopY = Math.min(footerTopY, widget.getY());
                continue;
            }
            if (widget.getWidth() == 150 && widget.getHeight() == 20 && widget.getY() >= 55) {
                vanillaBodyButtons.add(widget);
            }
        }

        if (vanillaBodyButtons.isEmpty()) {
            return;
        }

        vanillaBodyButtons.sort(Comparator.comparingInt(AbstractWidget::getY).thenComparingInt(AbstractWidget::getX));

        int baseStartY = vanillaBodyButtons.get(0).getY();

        List<AbstractWidget> merged = new ArrayList<>(vanillaBodyButtons.size() + this.nocto$gridEntries.size());
        Set<NoctoScreenHookEngine.GridButtonEntry> placed = java.util.Collections.newSetFromMap(new IdentityHashMap<>());

        for (NoctoScreenHookEngine.GridButtonEntry entry : this.nocto$gridEntries) {
            if (entry.afterIndex() <= 0 && placed.add(entry)) {
                merged.add(entry.button());
            }
        }

        for (int i = 0; i < vanillaBodyButtons.size(); i++) {
            merged.add(vanillaBodyButtons.get(i));
            int oneBasedIndex = i + 1;
            for (NoctoScreenHookEngine.GridButtonEntry entry : this.nocto$gridEntries) {
                if (entry.afterIndex() == oneBasedIndex && placed.add(entry)) {
                    merged.add(entry.button());
                }
            }
        }

        for (NoctoScreenHookEngine.GridButtonEntry entry : this.nocto$gridEntries) {
            if (placed.add(entry)) {
                merged.add(entry.button());
            }
        }

        int rowStep = 24;
        int totalRows = (merged.size() + 1) / 2;
        int totalHeight = totalRows * rowStep;
        int startY = baseStartY;
        int maxBottom = footerTopY - 8;
        if (startY + totalHeight > maxBottom) {
            startY = Math.max(58, maxBottom - totalHeight);
        }

        int leftColX = this.width / 2 - 154;
        int rightColX = this.width / 2 + 4;

        for (int i = 0; i < merged.size(); i++) {
            AbstractWidget widget = merged.get(i);
            int row = i / 2;
            int col = i % 2;
            widget.setPosition(col == 0 ? leftColX : rightColX, startY + row * rowStep);
        }
    }
}
