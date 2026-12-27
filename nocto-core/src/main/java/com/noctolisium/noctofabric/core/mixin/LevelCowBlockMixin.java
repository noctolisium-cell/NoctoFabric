package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.world.NoctoCowOverlayManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Автоматически фиксирует исходный BlockState в RAM-оверлее NoctoCowOverlayManager
 * перед любым изменением блока в измерении с режимом WorldPersistenceMode.COPY_ON_WRITE
 * (ломание/установка игроком, взрывы, способности боссов, поршни, огонь).
 */
@Mixin(Level.class)
public abstract class LevelCowBlockMixin {

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"))
    private void nocto$recordCowSnapshot(BlockPos pos, BlockState newState, int flags, int recursionLeft, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof ServerLevel serverLevel && !NoctoCowOverlayManager.isRollingBack()) {
            NoctoCowOverlayManager.recordBeforeModify(serverLevel, pos);
        }
    }
}
