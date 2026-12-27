package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.config.AttributeCapConfig;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ядровый Mixin на RangedAttribute (Minecraft 26.4.1):
 * снимает ванильные потолки MAX_HEALTH (1024), ARMOR (30), ARMOR_TOUGHNESS (20), ATTACK_DAMAGE (2048) и др.
 * Поддерживает как стартовые лимиты, так и динамическое расширение из сторонних модов через AttributeCapConfig.
 */
@Mixin(RangedAttribute.class)
public abstract class RangedAttributeMixin extends Attribute {

    @Shadow
    @Final
    @Mutable
    private double minValue;

    @Shadow
    @Final
    @Mutable
    private double maxValue;

    protected RangedAttributeMixin(String descriptionId, double defaultValue) {
        super(descriptionId, defaultValue);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void nocto$applyUncappedBounds(String descriptionId, double defaultValue, double min, double max, CallbackInfo ci) {
        this.minValue = AttributeCapConfig.resolveMin(descriptionId, this.minValue);
        this.maxValue = AttributeCapConfig.resolveMax(descriptionId, this.maxValue);
    }

    @Inject(method = "getMaxValue", at = @At("HEAD"), cancellable = true)
    private void nocto$dynamicMaxValue(CallbackInfoReturnable<Double> cir) {
        double resolved = AttributeCapConfig.resolveMax(this.getDescriptionId(), this.maxValue);
        if (resolved != this.maxValue) {
            cir.setReturnValue(resolved);
        }
    }

    @Inject(method = "sanitizeValue", at = @At("HEAD"), cancellable = true)
    private void nocto$dynamicSanitize(double value, CallbackInfoReturnable<Double> cir) {
        if (Double.isNaN(value)) {
            cir.setReturnValue(this.minValue);
            return;
        }
        double effectiveMin = AttributeCapConfig.resolveMin(this.getDescriptionId(), this.minValue);
        double effectiveMax = AttributeCapConfig.resolveMax(this.getDescriptionId(), this.maxValue);
        cir.setReturnValue(Math.clamp(value, effectiveMin, effectiveMax));
    }
}
