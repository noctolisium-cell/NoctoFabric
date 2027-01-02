package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.config.NoctoWorldHeightConfig;
import net.minecraft.world.level.dimension.DimensionType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Расширяет высоту ванильного Overworld в DimensionType с 384 (-64..319) до 1024 (-64..959, 64 секции).
 * Мутация выполняется непосредственно в конструкторе record DimensionType, поэтому:
 *  - minY(), height() и logicalHeight() сразу возвращают 1024-значения везде в движке;
 *  - DIRECT_CODEC и NETWORK_CODEC автоматически синхронизируют высоту 1024 с клиентами;
 *  - существующие миры и уровень бедрока (-64) / моря (63) сохраняют полную совместимость;
 *  - датапаки с уже заданной нестандартной высотой (> 384) не перезаписываются.
 */
@Mixin(DimensionType.class)
public abstract class DimensionTypeHeightMixin {
    @Shadow @Final private boolean hasSkyLight;
    @Shadow @Final private boolean hasCeiling;
    @Shadow @Final private boolean hasEnderDragonFight;

    @Shadow @Final @Mutable private int minY;
    @Shadow @Final @Mutable private int height;
    @Shadow @Final @Mutable private int logicalHeight;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void noctofabric$expandOverworldHeight(CallbackInfo ci) {
        if (!NoctoWorldHeightConfig.isEnabled()) {
            return;
        }
        // Точная сигнатура ванильного Overworld: есть небо, нет потолка Незера, нет дракона Энда, 384 высоты
        if (this.hasSkyLight && !this.hasCeiling && !this.hasEnderDragonFight
                && this.minY == -64 && this.height == 384) {
            int targetMinY = NoctoWorldHeightConfig.overworldMinY();
            int targetHeight = NoctoWorldHeightConfig.overworldHeight();
            if (targetHeight > this.height || targetMinY != this.minY) {
                this.minY = targetMinY;
                this.height = targetHeight;
                if (NoctoWorldHeightConfig.isScaleLogicalHeight() || this.logicalHeight == 384) {
                    this.logicalHeight = targetHeight;
                }
            }
        }
    }
}
