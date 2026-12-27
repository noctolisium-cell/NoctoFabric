package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.world.NoctoTrackingConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Расширяет радиус трекинга мировых боссов и выбранных EntityType на огромной карте
 * (например, 16+ чанков / 256+ блоков вместо ванильных 64–80 блоков).
 */
@Mixin(EntityType.class)
public abstract class EntityTypeTrackingMixin {

    @Inject(method = "clientTrackingRange", at = @At("RETURN"), cancellable = true)
    private void nocto$overrideTrackingRange(CallbackInfoReturnable<Integer> cir) {
        if (!NoctoTrackingConfig.isEnabled()) {
            return;
        }
        EntityType<?> self = (EntityType<?>) (Object) this;
        Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(self);
        if (key != null) {
            int resolved = NoctoTrackingConfig.resolveTrackingChunks(key.toString(), cir.getReturnValue());
            if (resolved != cir.getReturnValue()) {
                cir.setReturnValue(resolved);
            }
        }
    }
}
