package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.render.NoctoUpscalerRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Клиентский Mixin рендера камеры для темпоральных апскейлеров (DLSS / FSR 2–4 / XeSS / Native TAA):
 * отслеживает начало и конец мирового прохода (раздельный масштаб мира и 100% нативного HUD)
 * и подаёт время кадра в NoctoUpscalerRuntime.
 */
@Mixin(GameRenderer.class)
public abstract class UpscalerCameraJitterMixin {
    @Shadow
    @Final
    private Minecraft minecraft;

    private long nocto$lastFrameNs = 0L;

    @Inject(method = "renderLevel", at = @At("HEAD"), require = 0)
    private void nocto$beginUpscalerWorldPass(CallbackInfo ci) {
        long now = System.nanoTime();
        float deltaMs = nocto$lastFrameNs > 0L ? (now - nocto$lastFrameNs) / 1_000_000.0f : 16.6f;
        nocto$lastFrameNs = now;

        int displayW = minecraft.getWindow().getWidth();
        int displayH = minecraft.getWindow().getHeight();
        NoctoUpscalerRuntime.beginWorldPass(displayW, displayH, deltaMs);
    }

    @Inject(method = "renderLevel", at = @At("RETURN"), require = 0)
    private void nocto$endUpscalerWorldPass(CallbackInfo ci) {
        NoctoUpscalerRuntime.endWorldPass();
    }
}
