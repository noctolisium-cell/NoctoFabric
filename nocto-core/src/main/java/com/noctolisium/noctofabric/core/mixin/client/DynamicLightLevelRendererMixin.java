package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.render.NoctoDynamicLightsEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.lighting.LightEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Подмешивает встроенное динамическое освещение NoctoFabric прямо в движок света (LightEngine),
 * благодаря чему свет работает и в ванильном рендере, и в Sodium 0.9.4+mc26.4.
 */
@Mixin(LightEngine.class)
public abstract class DynamicLightLevelRendererMixin {
    @Inject(method = "getLightValue", at = @At("RETURN"), cancellable = true, require = 0)
    private void noctofabric$applyDynamicLight(BlockPos pos, CallbackInfoReturnable<Integer> cir) {
        if (pos == null || !NoctoDynamicLightsEngine.hasActiveSources()) {
            return;
        }
        int dyn = NoctoDynamicLightsEngine.getDynamicLightLevel(pos.getX(), pos.getY(), pos.getZ());
        if (dyn > cir.getReturnValueI()) {
            cir.setReturnValue(dyn);
        }
    }
}
