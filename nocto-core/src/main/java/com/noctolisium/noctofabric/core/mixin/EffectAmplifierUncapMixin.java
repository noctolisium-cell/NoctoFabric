package com.noctolisium.noctofabric.core.mixin;

import net.minecraft.server.commands.EffectCommands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Снимает ванильное ограничение уровня эффекта (255) в команде /effect give -> до 1 000 000.
 */
@Mixin(EffectCommands.class)
public abstract class EffectAmplifierUncapMixin {

    @ModifyConstant(method = "register", constant = @Constant(intValue = 255), require = 0)
    private static int nocto$uncapEffectCommandAmplifier(int original) {
        return 1_000_000;
    }
}
