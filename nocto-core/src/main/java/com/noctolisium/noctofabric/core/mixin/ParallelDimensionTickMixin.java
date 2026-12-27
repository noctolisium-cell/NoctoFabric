package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.threading.NoctoParallelEngine;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.BooleanSupplier;

/**
 * Ядровый Mixin параллельного тика измерений (модель DimThread / Moonrise):
 * - Overworld тикает на главном потоке сервера;
 * - Nether, End, кастомные миры и временные арены NoctoInstanceLevel тикают параллельно на пуле ядер CPU;
 * - Строгий фазовый барьер awaitDimensionTickBatch() гарантирует завершение всех потоков до конца тика.
 */
@Mixin(MinecraftServer.class)
public abstract class ParallelDimensionTickMixin {

    @Inject(method = "tickChildren", at = @At("HEAD"))
    private void nocto$beginParallelDimBatch(BooleanSupplier hasTimeLeft, CallbackInfo ci) {
        NoctoParallelEngine.beginDimensionTickBatch();
    }

    @Redirect(
            method = "tickChildren",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"
            )
    )
    private void nocto$dispatchDimensionTick(ServerLevel level, BooleanSupplier hasTimeLeft) {
        if (NoctoParallelEngine.shouldRunOffMainThread(level)) {
            NoctoParallelEngine.submitDimensionTick(level, hasTimeLeft);
        } else {
            level.tick(hasTimeLeft);
        }
    }

    @Inject(method = "tickChildren", at = @At("TAIL"))
    private void nocto$awaitParallelDimBatch(CallbackInfo ci) {
        NoctoParallelEngine.awaitDimensionTickBatch();
    }
}
