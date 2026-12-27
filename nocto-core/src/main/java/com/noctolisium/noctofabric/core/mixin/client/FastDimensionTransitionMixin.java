package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.api.client.NoctoClientState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Клиентский Mixin для мгновенного выхода из ванильного LevelLoadingScreen при переходе через NoctoFastTeleport.
 * Как только клиент получил мир и локального игрока, экран загрузки закрывается в первый же тик без 1-2 сек паузы.
 */
@Mixin(LevelLoadingScreen.class)
public abstract class FastDimensionTransitionMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void nocto$skipLoadingDelayOnFastTeleport(CallbackInfo ci) {
        if (!NoctoClientState.isFastTeleportActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.level != null) {
            int cx = mc.player.blockPosition().getX() >> 4;
            int cz = mc.player.blockPosition().getZ() >> 4;
            if (mc.level.hasChunk(cx, cz)) {
                NoctoClientState.consumeFastTeleportWindow();
                mc.setScreenAndShow(null);
                ci.cancel();
            }
        }
    }
}
