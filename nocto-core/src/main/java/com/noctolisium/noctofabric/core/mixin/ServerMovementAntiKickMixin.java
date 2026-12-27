package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.world.NoctoMovementGuard;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ядровый Mixin защиты от ложных серверных киков и откатов:
 * 1. Пропускает проверку "moved too quickly" для игроков с рывками, высокой скоростью или после NoctoFastTeleport.
 * 2. Сбрасывает счётчики зависания в воздухе (aboveGroundTickCount / aboveGroundVehicleTickCount),
 *    если у игрока обнаружены предметы полёта/глайда (DataComponents.GLIDER, noctofabric:flight_grant),
 *    эффекты левитации/парения или активный скилл полёта.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerMovementAntiKickMixin {
    @Shadow
    public ServerPlayer player;

    @Shadow
    private int aboveGroundTickCount;

    @Shadow
    private int aboveGroundVehicleTickCount;

    @Inject(method = "shouldCheckPlayerMovement", at = @At("HEAD"), cancellable = true)
    private void nocto$bypassMovedTooQuickly(boolean isFallFlying, CallbackInfoReturnable<Boolean> cir) {
        if (this.player != null && NoctoMovementGuard.shouldBypassMovementCheck(this.player)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void nocto$preventAccidentalFlightKick(CallbackInfo ci) {
        if (this.player != null && (this.aboveGroundTickCount > 0 || this.aboveGroundVehicleTickCount > 0)) {
            if (NoctoMovementGuard.hasFlightOrGlideProtection(this.player)) {
                this.aboveGroundTickCount = 0;
                this.aboveGroundVehicleTickCount = 0;
            }
        }
    }
}
