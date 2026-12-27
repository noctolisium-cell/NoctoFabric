package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.world.NoctoWorldProtectionConfig;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ядровый Mixin защиты регион-файлов (.mca) от записи для измерений в режимах READ_ONLY и COPY_ON_WRITE.
 * Перехватывает ChunkMap#save и ChunkMap#saveAllChunks на уровне точки сохранения,
 * сохраняя полную совместимость с многопоточной загрузкой чанков (C2ME / Lithium).
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapPersistenceMixin {
    @Shadow
    @Final
    ServerLevel level;

    @Inject(method = "save", at = @At("HEAD"), cancellable = true)
    private void nocto$blockChunkSaveWhenProtected(ChunkAccess chunk, CallbackInfoReturnable<Boolean> cir) {
        if (level != null && NoctoWorldProtectionConfig.isDiskWriteBlocked(level.dimension().identifier().toString())) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "saveAllChunks", at = @At("HEAD"), cancellable = true)
    private void nocto$blockSaveAllWhenProtected(boolean flushStorage, CallbackInfo ci) {
        if (level != null && NoctoWorldProtectionConfig.isDiskWriteBlocked(level.dimension().identifier().toString())) {
            ci.cancel();
        }
    }
}
