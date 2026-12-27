package com.noctolisium.noctofabric.core.mixin.client;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Клиентский Mixin снижения FPS при свёрнутом/неактивном окне игры под Minecraft 26.4.1
 * (в 26.x лимит кадров вынесен из Minecraft в FramerateLimitTracker).
 */
@Mixin(FramerateLimitTracker.class)
public abstract class UnfocusedFpsMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    @Inject(method = "getFramerateLimit", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$limitUnfocusedFps(CallbackInfoReturnable<Integer> cir) {
        if (NoctoGraphicsConfig.isReduceFpsWhenUnfocused() && this.minecraft != null && !this.minecraft.isWindowActive()) {
            int limit = NoctoGraphicsConfig.unfocusedFpsLimit();
            if (cir.getReturnValue() > limit) {
                cir.setReturnValue(limit);
            }
        }
    }
}
