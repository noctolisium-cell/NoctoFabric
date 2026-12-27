package com.noctolisium.noctofabric.core.threading;

import com.noctolisium.noctofabric.api.config.NoctoParallelConfig;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.world.NoctoInstanceManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Ядровый планировщик распараллеливания NoctoFabric по ядрам CPU (Java 25):
 * 1. CPU Worker Pool (ForkJoinPool) — параллельный тик измерений/инстансов, массовые AoE-расчёты и пересчёт статов;
 * 2. Virtual Threads I/O Pool — неблокирующие операции БД, конфигов и очистки временных папок;
 * 3. Фазовый барьер тика измерений: Overworld тикает на главном потоке, остальные миры/арены — параллельно на ядрах CPU,
 *    затем строгий await перед завершением тика (без гонок и потери исключений).
 */
public final class NoctoParallelEngine {
    private static final ThreadLocal<Boolean> IS_DIMENSION_WORKER = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile ForkJoinPool cpuPool;
    private static volatile ExecutorService ioPool;

    private static final List<CompletableFuture<Void>> ACTIVE_DIM_TASKS = new ArrayList<>();
    private static long batchStartNs = 0L;

    private static final AtomicLong TOTAL_PARALLEL_DIM_TICKS = new AtomicLong(0);
    private static volatile long lastBatchMicros = 0L;

    private NoctoParallelEngine() {}

    public static synchronized void init() {
        if (cpuPool != null && !cpuPool.isShutdown()) {
            return;
        }
        int threads = NoctoParallelConfig.workerThreads();
        ForkJoinPool.ForkJoinWorkerThreadFactory factory = pool -> {
            ForkJoinWorkerThread worker = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
            worker.setName("Nocto-CPU-" + worker.getPoolIndex());
            worker.setDaemon(true);
            return worker;
        };
        cpuPool = new ForkJoinPool(threads, factory, null, false);
        ioPool = Executors.newVirtualThreadPerTaskExecutor();
        NoctoFabricCore.LOGGER.info("NoctoParallelEngine запущен | CPU-воркеров: {} (ядер: {}) | I/O: Java 25 Virtual Threads",
                threads, Runtime.getRuntime().availableProcessors());
    }

    public static ForkJoinPool cpuPool() {
        if (cpuPool == null || cpuPool.isShutdown()) {
            init();
        }
        return cpuPool;
    }

    public static ExecutorService ioPool() {
        if (ioPool == null || ioPool.isShutdown()) {
            init();
        }
        return ioPool;
    }

    public static boolean isDimensionWorkerThread() {
        return Boolean.TRUE.equals(IS_DIMENSION_WORKER.get());
    }

    /**
     * Решает, можно ли безопасно вынести тик данного измерения на отдельный поток CPU.
     * Overworld всегда остаётся на главном потоке сервера для 100% совместимости с ванильными и сторонними модами.
     */
    public static boolean shouldRunOffMainThread(ServerLevel level) {
        if (!NoctoParallelConfig.isParallelDimensionsEnabled() || level == null || cpuPool == null || cpuPool.isShutdown()) {
            return false;
        }
        if (level.dimension() == Level.OVERWORLD) {
            return false;
        }
        if (NoctoParallelConfig.isParallelInstancesOnly()) {
            return NoctoInstanceManager.isInstanceDimension(level.dimension());
        }
        return true;
    }

    public static void beginDimensionTickBatch() {
        ACTIVE_DIM_TASKS.clear();
        batchStartNs = System.nanoTime();
    }

    public static void submitDimensionTick(ServerLevel level, BooleanSupplier hasTimeLeft) {
        TOTAL_PARALLEL_DIM_TICKS.incrementAndGet();
        CompletableFuture<Void> future = CompletableFuture.runAsync(() -> {
            IS_DIMENSION_WORKER.set(Boolean.TRUE);
            try {
                level.tick(hasTimeLeft);
            } finally {
                IS_DIMENSION_WORKER.set(Boolean.FALSE);
            }
        }, cpuPool());
        ACTIVE_DIM_TASKS.add(future);
    }

    public static void awaitDimensionTickBatch() {
        if (ACTIVE_DIM_TASKS.isEmpty()) {
            return;
        }
        try {
            CompletableFuture.allOf(ACTIVE_DIM_TASKS.toArray(CompletableFuture[]::new)).join();
            lastBatchMicros = (System.nanoTime() - batchStartNs) / 1_000L;
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.error("Ошибка в параллельном тике измерения (переход на безопасный режим): {}", e.getMessage(), e);
        } finally {
            ACTIVE_DIM_TASKS.clear();
        }
    }

    public static long totalParallelDimensionTicks() {
        return TOTAL_PARALLEL_DIM_TICKS.get();
    }

    public static long lastBatchMicros() {
        return lastBatchMicros;
    }

    public static String telemetrySummary() {
        int threads = cpuPool != null ? cpuPool.getParallelism() : 0;
        return "threads=" + threads + ", parallelDimTicks=" + TOTAL_PARALLEL_DIM_TICKS.get() + ", lastBatch=" + lastBatchMicros + "us";
    }

    public static synchronized void shutdown() {
        ACTIVE_DIM_TASKS.clear();
        if (cpuPool != null) {
            cpuPool.shutdownNow();
            cpuPool = null;
        }
        if (ioPool != null) {
            ioPool.shutdownNow();
            ioPool = null;
        }
    }
}
