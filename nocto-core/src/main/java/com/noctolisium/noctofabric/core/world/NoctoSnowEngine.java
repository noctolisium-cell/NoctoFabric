package com.noctolisium.noctofabric.core.world;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ядровый движок накопления снега на ступеньках и полублоках (NoctoSnowEngine).
 * Работает на уровне базовых миксинов SnowLayerBlock + BlockStateBase#getOffset:
 * - Снег естественно выпадает во время снегопада и накапливается (1..8 слоёв) на любых ванильных и модовых
 *   ступеньках (StairBlock) и полублоках (SlabBlock).
 * - На нижних полублоках (SlabType.BOTTOM) визуальная модель, хитбокс и коллизия снега опускаются на -0.5 блока,
 *   чтобы снег лежал вплотную к поверхности без «висящего» зазора (100% совместимо с Vanilla и Sodium/Vulkan).
 * - Не меняет BlockState ванильных ступенек/полублоков, поэтому миры остаются 100% совместимыми с ваниллой.
 */
public final class NoctoSnowEngine {
    private static volatile boolean enabled = true;
    private static final Map<Long, Double> RENDER_Y_OFFSETS = new ConcurrentHashMap<>();

    private NoctoSnowEngine() {}

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        enabled = value;
        if (!value) {
            RENDER_Y_OFFSETS.clear();
        }
    }

    public static boolean isSupportedSnowBase(BlockState belowState) {
        if (belowState == null) return false;
        return belowState.getBlock() instanceof SlabBlock
                || belowState.getBlock() instanceof StairBlock;
    }

    public static boolean isBottomSlab(BlockState belowState) {
        if (belowState == null) return false;
        return belowState.getBlock() instanceof SlabBlock
                && belowState.hasProperty(SlabBlock.TYPE)
                && belowState.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
    }

    public static double trackSnowOffset(BlockPos snowPos, BlockState belowState) {
        if (snowPos == null) return 0.0;
        long key = snowPos.asLong();
        if (isBottomSlab(belowState)) {
            RENDER_Y_OFFSETS.put(key, -0.5);
            return -0.5;
        }
        RENDER_Y_OFFSETS.remove(key);
        return 0.0;
    }

    public static double getTrackedYOffset(BlockPos snowPos) {
        if (!enabled || snowPos == null) return 0.0;
        Double val = RENDER_Y_OFFSETS.get(snowPos.asLong());
        return val != null ? val : 0.0;
    }

    public static void clearOffsets() {
        RENDER_Y_OFFSETS.clear();
    }
}
