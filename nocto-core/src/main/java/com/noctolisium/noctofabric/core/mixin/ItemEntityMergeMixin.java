package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.world.NoctoDropMergeEngine;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Расширяет радиус слияния выброшенных предметов (NoctoDropMergeEngine),
 * снижая количество ItemEntity на фабриках и аренах боссов.
 */
@Mixin(ItemEntity.class)
public abstract class ItemEntityMergeMixin {
    @Inject(method = "mergeWithNeighbours", at = @At("HEAD"), require = 0)
    private void noctofabric$extendedMerge(CallbackInfo ci) {
        NoctoDropMergeEngine.tryExtendedMerge((ItemEntity) (Object) this);
    }
}
