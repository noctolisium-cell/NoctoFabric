package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.core.foundation.NoctoLifecycle;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Собственный базовый Mixin входа и выхода игроков (PlayerList) для NoctoLifecycle.
 */
@Mixin(PlayerList.class)
public abstract class NoctoPlayerConnectionMixin {

    @Inject(method = "placeNewPlayer", at = @At("RETURN"), require = 0)
    private void nocto$onPlayerJoin(Connection connection, ServerPlayer player, CommonListenerCookie cookie, CallbackInfo ci) {
        NoctoLifecycle.firePlayerJoin(player);
    }

    @Inject(method = "remove", at = @At("HEAD"), require = 0)
    private void nocto$onPlayerDisconnect(ServerPlayer player, CallbackInfo ci) {
        NoctoLifecycle.firePlayerDisconnect(player);
    }
}
