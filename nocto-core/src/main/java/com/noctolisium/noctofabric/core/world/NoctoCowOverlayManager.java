package com.noctolisium.noctofabric.core.world;

import com.noctolisium.noctofabric.api.world.NoctoWorldProtectionConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Iterator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Компактный RAM-оверлей Copy-on-Write (CoW) для измерений в режиме WorldPersistenceMode.COPY_ON_WRITE.
 * Запоминает исходный BlockState только при первом изменении блока (упакованный long BlockPos) —
 * позволяет мгновенно откатить арену/локацию после боя без перезагрузки чанков и без записи в .mca.
 */
public final class NoctoCowOverlayManager {
    private static final Map<ResourceKey<Level>, Map<Long, BlockState>> ORIGINAL_STATES = new ConcurrentHashMap<>();
    private static final ThreadLocal<Boolean> ROLLING_BACK = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private NoctoCowOverlayManager() {}

    public static boolean isRollingBack() {
        return Boolean.TRUE.equals(ROLLING_BACK.get());
    }

    /**
     * Фиксирует исходный блок перед изменением, если измерение работает в режиме COPY_ON_WRITE.
     */
    public static void recordBeforeModify(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || isRollingBack()) {
            return;
        }
        String dimId = level.dimension().identifier().toString();
        if (!NoctoWorldProtectionConfig.isCopyOnWrite(dimId)) {
            return;
        }
        Map<Long, BlockState> map = ORIGINAL_STATES.computeIfAbsent(level.dimension(), _ -> new ConcurrentHashMap<>());
        long packed = pos.asLong();
        if (!map.containsKey(packed)) {
            map.putIfAbsent(packed, level.getBlockState(pos));
        }
    }

    /**
     * Мгновенно откатывает все изменённые блоки в измерении обратно к исходному состоянию карты.
     */
    public static int rollbackDimension(ServerLevel level) {
        if (level == null) {
            return 0;
        }
        Map<Long, BlockState> map = ORIGINAL_STATES.remove(level.dimension());
        if (map == null || map.isEmpty()) {
            return 0;
        }
        int restored = 0;
        ROLLING_BACK.set(Boolean.TRUE);
        try {
            for (Map.Entry<Long, BlockState> entry : map.entrySet()) {
                BlockPos pos = BlockPos.of(entry.getKey());
                level.setBlock(pos, entry.getValue(), 3);
                restored++;
            }
        } finally {
            ROLLING_BACK.set(Boolean.FALSE);
        }
        return restored;
    }

    /**
     * Мгновенно откатывает только изменённые блоки внутри заданного радиуса (например, после боя с боссом).
     */
    public static int rollbackRadius(ServerLevel level, BlockPos center, int radius) {
        if (level == null || center == null || radius <= 0) {
            return 0;
        }
        Map<Long, BlockState> map = ORIGINAL_STATES.get(level.dimension());
        if (map == null || map.isEmpty()) {
            return 0;
        }
        double radiusSqr = (double) radius * (double) radius;
        int restored = 0;

        ROLLING_BACK.set(Boolean.TRUE);
        try {
            Iterator<Map.Entry<Long, BlockState>> it = map.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<Long, BlockState> entry = it.next();
                BlockPos pos = BlockPos.of(entry.getKey());
                if (pos.distSqr(center) <= radiusSqr) {
                    level.setBlock(pos, entry.getValue(), 3);
                    it.remove();
                    restored++;
                }
            }
        } finally {
            ROLLING_BACK.set(Boolean.FALSE);
        }
        return restored;
    }

    public static int dirtyBlockCount(ResourceKey<Level> dimension) {
        Map<Long, BlockState> map = dimension == null ? null : ORIGINAL_STATES.get(dimension);
        return map != null ? map.size() : 0;
    }

    public static void clearAll() {
        ORIGINAL_STATES.clear();
    }
}
