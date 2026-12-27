package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneTrigger;
import com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry;
import com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Рендерит активную загрузочную катсцену NoctoFabric поверх ванильного экрана загрузки мира / измерения.
 * Если катсцены выключены или не подходят по фильтру измерения — оставляет стандартный экран Minecraft.
 */
@Mixin(LevelLoadingScreen.class)
public abstract class LoadingCutsceneScreenMixin {

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void nocto$renderLoadingCutscene(GuiGraphicsExtractor g, CallbackInfo ci) {
        if (!NoctoLoadingCutsceneRegistry.isGloballyEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        String dimId = "*";
        LoadingCutsceneTrigger trigger = LoadingCutsceneTrigger.WORLD_JOIN;
        if (mc != null && mc.level != null) {
            dimId = mc.level.dimension().identifier().toString();
            trigger = LoadingCutsceneTrigger.DIMENSION_CHANGE;
        }
        if (!NoctoLoadingCutsceneRegistry.hasActiveFor(trigger)) {
            return;
        }
        NoctoLoadingCutsceneEngine.renderLoadingOverlay(g, trigger, dimId, -1f);
    }
}
