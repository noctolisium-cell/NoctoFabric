package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.foundation.NoctoLifecycle;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Собственный базовый Mixin жизненного цикла и тиков MinecraftServer для NoctoLifecycle.
 */
@Mixin(MinecraftServer.class)
public abstract class NoctoServerLifecycleMixin {

    @Inject(method = "tickServer", at = @At("HEAD"), require = 0)
    private void nocto$onServerTickStart(BooleanSupplier haveTime, CallbackInfo ci) {
        NoctoLifecycle.fireServerTickStart((MinecraftServer) (Object) this);
    }

    @Inject(method = "tickServer", at = @At("RETURN"), require = 0)
    private void nocto$onServerTickEnd(BooleanSupplier haveTime, CallbackInfo ci) {
        NoctoLifecycle.fireServerTickEnd((MinecraftServer) (Object) this);
    }

    @Inject(method = "stopServer", at = @At("HEAD"), require = 0)
    private void nocto$onServerStopping(CallbackInfo ci) {
        NoctoLifecycle.fireServerStopping((MinecraftServer) (Object) this);
    }
}
