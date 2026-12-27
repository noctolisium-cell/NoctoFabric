package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.world.NoctoSnowEngine;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Разрешает снегу (SnowLayerBlock) выпадать, держаться и накапливаться (1..8 слоёв)
 * на любых ступеньках и полублоках, а на нижних полублоках опускает хитбокс и коллизию на -0.5.
 */
@Mixin(SnowLayerBlock.class)
public abstract class SnowLayerSupportMixin {

    @Inject(method = "canSurvive", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$allowSnowOnStairsAndSlabs(BlockState state, LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (!NoctoSnowEngine.isEnabled() || level == null || pos == null) return;
        BlockState below = level.getBlockState(pos.below());
        if (NoctoSnowEngine.isSupportedSnowBase(below)) {
            NoctoSnowEngine.trackSnowOffset(pos, below);
            if (!cir.getReturnValueZ()) {
                cir.setReturnValue(true);
            }
        } else {
            NoctoSnowEngine.trackSnowOffset(pos, null);
        }
    }

    @Inject(method = "getShape", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$shiftOutlineOnBottomSlab(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx, CallbackInfoReturnable<VoxelShape> cir) {
        if (!NoctoSnowEngine.isEnabled() || level == null || pos == null) return;
        BlockState below = level.getBlockState(pos.below());
        double dy = NoctoSnowEngine.trackSnowOffset(pos, below);
        if (dy != 0.0 && cir.getReturnValue() != null) {
            cir.setReturnValue(cir.getReturnValue().move(0.0, dy, 0.0));
        }
    }

    @Inject(method = "getCollisionShape", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$shiftCollisionOnBottomSlab(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx, CallbackInfoReturnable<VoxelShape> cir) {
        if (!NoctoSnowEngine.isEnabled() || level == null || pos == null) return;
        BlockState below = level.getBlockState(pos.below());
        double dy = NoctoSnowEngine.trackSnowOffset(pos, below);
        if (dy != 0.0 && cir.getReturnValue() != null) {
            cir.setReturnValue(cir.getReturnValue().move(0.0, dy, 0.0));
        }
    }

    @Inject(method = "getVisualShape", at = @At("RETURN"), cancellable = true, require = 0)
    private void nocto$shiftVisualShapeOnBottomSlab(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx, CallbackInfoReturnable<VoxelShape> cir) {
        if (!NoctoSnowEngine.isEnabled() || level == null || pos == null) return;
        BlockState below = level.getBlockState(pos.below());
        double dy = NoctoSnowEngine.trackSnowOffset(pos, below);
        if (dy != 0.0 && cir.getReturnValue() != null) {
            cir.setReturnValue(cir.getReturnValue().move(0.0, dy, 0.0));
        }
    }
}
