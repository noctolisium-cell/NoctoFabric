package com.noctolisium.noctofabric.core.world;

import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Бюджетный пошаговый вставщик структур и блюпринтов заводов:
 * распределяет вставку десятков тысяч блоков по тикам в рамках жёсткого лимита времени
 * (по умолчанию 1.5 мс/тик), чтобы спавн арен, данжей и чертежей не вешал сервер фризами.
 */
public final class NoctoStructureStreamer {
    public record BlockPlacement(BlockPos pos, BlockState state, int flags) {
        public BlockPlacement(BlockPos pos, BlockState state) {
            this(pos, state, Block.UPDATE_CLIENTS);
        }
    }

    private static volatile long maxBudgetNanos = 1_500_000L; // 1.5 ms на тик
    private static final Deque<StreamJob> JOBS = new ConcurrentLinkedDeque<>();
    private static final AtomicInteger TOTAL_PLACED = new AtomicInteger(0);

    private NoctoStructureStreamer() {}

    public static void setBudgetMicros(long budgetMicros) {
        maxBudgetNanos = Math.max(250_000L, budgetMicros * 1_000L);
    }

    public static void enqueue(ServerLevel level, List<BlockPlacement> placements, Runnable onComplete) {
        if (level == null || placements == null || placements.isEmpty()) {
            if (onComplete != null) {
                onComplete.run();
            }
            return;
        }
        JOBS.addLast(new StreamJob(level, new ArrayDeque<>(placements), onComplete));
    }

    public static void tickServer() {
        if (JOBS.isEmpty()) {
            return;
        }
        long deadline = System.nanoTime() + maxBudgetNanos;
        int placedThisTick = 0;

        while (!JOBS.isEmpty() && System.nanoTime() < deadline) {
            StreamJob job = JOBS.peekFirst();
            if (job == null) {
                break;
            }
            while (!job.queue.isEmpty()) {
                BlockPlacement bp = job.queue.pollFirst();
                if (bp != null && bp.pos() != null && bp.state() != null) {
                    job.level.setBlock(bp.pos(), bp.state(), bp.flags());
                    placedThisTick++;
                }
                if ((placedThisTick & 31) == 31 && System.nanoTime() >= deadline) {
                    break;
                }
            }
            if (job.queue.isEmpty()) {
                JOBS.pollFirst();
                if (job.onComplete != null) {
                    try {
                        job.onComplete.run();
                    } catch (Throwable t) {
                        NoctoFabricCore.LOGGER.error("[NoctoStructureStreamer] Ошибка onComplete: {}", t.getMessage());
                    }
                }
            }
        }
        if (placedThisTick > 0) {
            TOTAL_PLACED.addAndGet(placedThisTick);
        }
    }

    public static int activeJobCount() {
        return JOBS.size();
    }

    public static int queuedBlockCount() {
        int sum = 0;
        for (StreamJob job : JOBS) {
            sum += job.queue.size();
        }
        return sum;
    }

    public static int totalBlocksPlaced() {
        return TOTAL_PLACED.get();
    }

    public static void cancelAll() {
        JOBS.clear();
    }

    private record StreamJob(ServerLevel level, Deque<BlockPlacement> queue, Runnable onComplete) {}
}
