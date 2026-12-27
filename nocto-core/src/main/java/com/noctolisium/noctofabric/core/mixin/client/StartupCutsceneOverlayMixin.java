package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneTrigger;
import com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry;
import com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.server.packs.resources.ReloadInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Разблокирует экран первичного запуска игры и перезагрузки ресурсов (LoadingOverlay, который в NeoForge залочен):
 * - По умолчанию (если ни один мод не зарегистрировал катсцену с GAME_STARTUP / RESOURCE_RELOAD) ничего не делает — 100% ванильный запуск.
 * - Если контент-мод зарегистрировал катсцену (даже на этапе PreLaunch) — рисует её с самого первого кадра запуска Minecraft
 *   с реальным прогрессом ReloadInstance#getActualProgress().
 */
@Mixin(LoadingOverlay.class)
public abstract class StartupCutsceneOverlayMixin {

    @Unique
    private static volatile boolean nocto$fieldsResolved = false;
    @Unique
    private static volatile Field nocto$reloadField = null;
    @Unique
    private static volatile Field nocto$fadeInField = null;

    @Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
    private void nocto$renderStartupCutscene(GuiGraphicsExtractor g, CallbackInfo ci) {
        NoctoLoadingCutsceneEngine.init();

        boolean isReload = nocto$isResourceReload();
        LoadingCutsceneTrigger trigger = isReload
                ? LoadingCutsceneTrigger.RESOURCE_RELOAD
                : LoadingCutsceneTrigger.GAME_STARTUP;

        if (!NoctoLoadingCutsceneRegistry.hasActiveFor(trigger)) {
            return;
        }

        float progress = nocto$readReloadProgress();
        NoctoLoadingCutsceneEngine.renderLoadingOverlay(g, trigger, "*", progress);
    }

    @Unique
    private void nocto$resolveFields() {
        if (nocto$fieldsResolved) return;
        nocto$fieldsResolved = true;
        try {
            for (Field f : LoadingOverlay.class.getDeclaredFields()) {
                if (ReloadInstance.class.isAssignableFrom(f.getType())) {
                    f.setAccessible(true);
                    nocto$reloadField = f;
                } else if (f.getType() == boolean.class && nocto$fadeInField == null) {
                    f.setAccessible(true);
                    nocto$fadeInField = f;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private boolean nocto$isResourceReload() {
        nocto$resolveFields();
        try {
            if (nocto$fadeInField != null) {
                return nocto$fadeInField.getBoolean(this);
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Unique
    private float nocto$readReloadProgress() {
        nocto$resolveFields();
        try {
            if (nocto$reloadField != null && nocto$reloadField.get(this) instanceof ReloadInstance ri) {
                return ri.getActualProgress();
            }
        } catch (Throwable ignored) {
        }
        return -1f;
    }
}
