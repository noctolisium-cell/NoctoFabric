package com.noctolisium.noctofabric.core.mixin.client;

import net.minecraft.client.ClientBrandRetriever;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Заменяет клиентский бренд в экране F3 с "fabric" на "NoctoFabric"
 * ("Minecraft 26.4.1 (26.4.1/NoctoFabric)"), сохраняя полную совместимость со всеми Fabric-модами.
 */
@Mixin(value = ClientBrandRetriever.class, priority = 2000)
public abstract class ClientBrandMixin {

    @Inject(method = "getClientModName", at = @At("HEAD"), cancellable = true, require = 0)
    private static void nocto$overrideClientBrand(CallbackInfoReturnable<String> cir) {
        cir.setReturnValue("NoctoFabric");
    }
}
