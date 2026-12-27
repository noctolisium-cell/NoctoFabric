package com.noctolisium.noctofabric.core.world;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Оптимизатор слияния дропа (Merge Radius) для фабрик, данжей и арен боссов:
 * объединяет одинаковые предметы в радиусе до 3.5 блоков (вместо ванильных 0.5),
 * резко снижая число ItemEntity и нагрузку на TPS и сетевой трафик.
 */
public final class NoctoDropMergeEngine {
    private static volatile boolean enabled = true;
    private static volatile double itemMergeRadius = 3.5;
    private static final AtomicLong MERGED_STACKS = new AtomicLong(0L);

    private NoctoDropMergeEngine() {}

    public static boolean isEnabled() { return enabled; }
    public static void setEnabled(boolean v) { enabled = v; }

    public static double itemMergeRadius() { return itemMergeRadius; }
    public static void setItemMergeRadius(double blocks) { itemMergeRadius = Math.clamp(blocks, 0.5, 12.0); }

    public static long totalMergedStacks() { return MERGED_STACKS.get(); }

    public static boolean tryExtendedMerge(ItemEntity self) {
        if (!enabled || self == null || self.isRemoved() || self.level().isClientSide()) {
            return false;
        }
        ItemStack selfStack = self.getItem();
        if (selfStack.isEmpty() || selfStack.getCount() >= selfStack.getMaxStackSize()) {
            return false;
        }

        double r = itemMergeRadius;
        if (r <= 0.6) {
            return false;
        }
        AABB box = self.getBoundingBox().inflate(r, Math.min(2.0, r * 0.5), r);
        List<ItemEntity> nearby = self.level().getEntitiesOfClass(
                ItemEntity.class, box,
                other -> other != self && !other.isRemoved() && ItemStack.isSameItemSameComponents(selfStack, other.getItem())
        );

        boolean mergedAny = false;
        for (ItemEntity other : nearby) {
            ItemStack otherStack = other.getItem();
            int room = selfStack.getMaxStackSize() - selfStack.getCount();
            if (room <= 0) {
                break;
            }
            int move = Math.min(room, otherStack.getCount());
            if (move > 0) {
                selfStack.grow(move);
                otherStack.shrink(move);
                self.setItem(selfStack);
                if (otherStack.isEmpty()) {
                    other.discard();
                } else {
                    other.setItem(otherStack);
                }
                MERGED_STACKS.incrementAndGet();
                mergedAny = true;
            }
        }
        return mergedAny;
    }
}
