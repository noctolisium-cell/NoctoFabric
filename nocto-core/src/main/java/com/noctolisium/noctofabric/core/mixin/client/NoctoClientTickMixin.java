package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.foundation.NoctoClientLifecycle;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Собственный базовый Mixin клиентских тиков Minecraft для NoctoClientLifecycle.
 */
@Mixin(Minecraft.class)
public abstract class NoctoClientTickMixin {

    @Inject(method = "tick", at = @At("RETURN"), require = 0)
    private void nocto$onClientTickEnd(CallbackInfo ci) {
        NoctoClientLifecycle.fireClientTickEnd((Minecraft) (Object) this);
    }
}
