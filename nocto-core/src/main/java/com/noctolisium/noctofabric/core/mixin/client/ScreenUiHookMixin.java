package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.ui.NoctoScreenHookEngine;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

/**
 * Универсальный хук для всех экранов Minecraft (TitleScreen, PauseScreen, OptionsScreen и экранов модов):
 * - Добавляет якорные кнопки из NoctoScreenRegistry (углы экрана / координаты) без дубликатов.
 * - Применяет модификаторы существующих кнопок (скрытие Realms, переименование и т.д.).
 */
@Mixin(Screen.class)
public abstract class ScreenUiHookMixin {

    @Shadow
    protected abstract <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget);

    @Shadow
    protected abstract void removeWidget(GuiEventListener widget);

    @Unique
    private final List<Button> nocto$anchoredButtons = new ArrayList<>();

    @Inject(method = "init()V", at = @At("TAIL"), require = 0)
    private void nocto$applyScreenHooksOnInit(CallbackInfo ci) {
        Screen self = (Screen) (Object) this;
        for (Button old : this.nocto$anchoredButtons) {
            this.removeWidget(old);
        }
        this.nocto$anchoredButtons.clear();

        List<Button> added = NoctoScreenHookEngine.buildAnchoredButtons(self);
        for (Button b : added) {
            this.addRenderableWidget(b);
            this.nocto$anchoredButtons.add(b);
        }

        NoctoScreenHookEngine.applyModifiers(self);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"), require = 0)
    private void nocto$repositionAnchoredButtons(CallbackInfo ci) {
        if (!this.nocto$anchoredButtons.isEmpty()) {
            NoctoScreenHookEngine.repositionAnchoredButtons((Screen) (Object) this, this.nocto$anchoredButtons);
        }
    }
}
