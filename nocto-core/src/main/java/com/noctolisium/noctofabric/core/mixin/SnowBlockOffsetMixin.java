package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.world.NoctoSnowEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Смещает визуальную модель SnowLayerBlock на -0.5 по Y при нахождении на нижнем полублоке.
 * Используется напрямую чанк-мешером Vanilla и Sodium 0.9.4+mc26.4 без потери FPS.
 */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class SnowBlockOffsetMixin {

    @Inject(method = "getOffset", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$offsetSnowModelOnBottomSlab(BlockPos pos, CallbackInfoReturnable<Vec3> cir) {
        if (!NoctoSnowEngine.isEnabled() || pos == null) return;
        BlockBehaviour.BlockStateBase self = (BlockBehaviour.BlockStateBase) (Object) this;
        if (!self.is(Blocks.SNOW)) return;

        double dy = NoctoSnowEngine.getTrackedYOffset(pos);
        if (dy != 0.0) {
            Vec3 base = cir.getReturnValue();
            cir.setReturnValue(base == null ? new Vec3(0.0, dy, 0.0) : base.add(0.0, dy, 0.0));
        }
    }
}
