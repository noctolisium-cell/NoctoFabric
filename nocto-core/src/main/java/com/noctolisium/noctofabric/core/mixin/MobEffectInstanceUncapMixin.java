package com.noctolisium.noctofabric.core.mixin;

import net.minecraft.world.effect.MobEffectInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Снимает ванильный clamp уровня эффекта (0..255) внутри MobEffectInstance -> до 1 000 000.
 */
@Mixin(MobEffectInstance.class)
public abstract class MobEffectInstanceUncapMixin {

    @ModifyConstant(method = "<init>*", constant = @Constant(intValue = 255), require = 0)
    private static int nocto$uncapMobEffectAmplifier(int original) {
        return 1_000_000;
    }
}
