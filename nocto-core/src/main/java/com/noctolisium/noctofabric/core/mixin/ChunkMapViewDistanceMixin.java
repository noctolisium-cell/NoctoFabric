package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Снимает ванильный потолок дальности прогрузки чанков (32 -> до 128)
 * в ChunkMap#setServerViewDistance для одиночной игры и выделенного сервера NoctoFabric.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapViewDistanceMixin {

    @ModifyConstant(method = "setServerViewDistance", constant = @Constant(intValue = 32), require = 0)
    private int nocto$uncapMaxViewDistance(int vanillaMax) {
        return Math.max(vanillaMax, NoctoGraphicsConfig.maxRenderDistance());
    }
}
