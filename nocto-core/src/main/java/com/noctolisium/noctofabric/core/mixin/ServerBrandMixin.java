package com.noctolisium.noctofabric.core.mixin;

import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Заменяет серверный бренд (в том числе интегрированного сервера в F3) с "fabric" на "NoctoFabric".
 */
@Mixin(value = MinecraftServer.class, priority = 2000)
public abstract class ServerBrandMixin {

    @Inject(method = "getServerModName", at = @At("HEAD"), cancellable = true, require = 0)
    private void nocto$overrideServerBrand(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("NoctoFabric");
    }
}
