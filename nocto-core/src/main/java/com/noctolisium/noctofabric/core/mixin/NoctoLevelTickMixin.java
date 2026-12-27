package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.foundation.NoctoLifecycle;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Собственный базовый Mixin тиков измерений ServerLevel для NoctoLifecycle.
 */
@Mixin(ServerLevel.class)
public abstract class NoctoLevelTickMixin {

    @Inject(method = "tick", at = @At("HEAD"), require = 0)
    private void nocto$onLevelTickStart(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        NoctoLifecycle.fireLevelTickStart((ServerLevel) (Object) this);
    }

    @Inject(method = "tick", at = @At("RETURN"), require = 0)
    private void nocto$onLevelTickEnd(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        NoctoLifecycle.fireLevelTickEnd((ServerLevel) (Object) this);
    }
}
