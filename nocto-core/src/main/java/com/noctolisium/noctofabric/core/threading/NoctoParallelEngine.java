package com.noctolisium.noctofabric.core.threading;

import com.noctolisium.noctofabric.api.config.NoctoParallelConfig;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.world.NoctoInstanceManager;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

/**
 * Ядровый планировщик распараллеливания NoctoFabric (Java 25, thermal-safe для Intel 12-14 Gen):
 * 1. CPU Worker Pool (ThreadPoolExecutor с allowCoreThreadTimeOut, без busy-spin ForkJoinPool) —
 *    потоки мгновенно паркуются ядром ОС при простое и освобождаются через 15 сек,
 *    не раскручивая все P/E-ядра в PL2/100°C;
 * 2. Virtual Threads I/O Pool — неблокирующие операции БД, конфигов и очистки временных папок;
 * 3. Фазовый барьер тика измерений + очередь безопасных междименшенных переходов (changeDimension)
 *    на главном потоке сервера.
 */
public final class NoctoParallelEngine {
    private static final ThreadLocal<Boolean> IS_DIMENSION_WORKER = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private static volatile ThreadPoolExecutor cpuPool;
    private static volatile ExecutorService ioPool;
    private static volatile int configuredThreads = 0;

    private static final List<CompletableFuture<Void>> ACTIVE_DIM_TASKS = new ArrayList<>();
    private static final Queue<Runnable> DEFERRED_MAIN_THREAD_ACTIONS = new ConcurrentLinkedQueue<>();
    private static long batchStartNs = 0L;

    private static final AtomicLong TOTAL_PARALLEL_DIM_TICKS = new AtomicLong(0);
    private static volatile long lastBatchMicros = 0L;

    private NoctoParallelEngine() {}

    public static synchronized void init() {
        if (cpuPool != null && !cpuPool.isShutdown()) {
            return;
        }
        int threads = NoctoParallelConfig.workerThreads();
        configuredThreads = threads;
        AtomicInteger idx = new AtomicInteger(0);
        ThreadFactory factory = r -> {
            Thread t = new Thread(r, "Nocto-CPU-" + idx.getAndIncrement());
            t.setDaemon(true);
            t.setPriority(Math.max(Thread.MIN_PRIORITY, Thread.NORM_PRIORITY - 1));
            return t;
        };
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                threads,
                threads,
                15L,
                TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(),
                factory
        );
        pool.allowCoreThreadTimeOut(true);
        cpuPool = pool;
        ioPool = Executors.newVirtualThreadPerTaskExecutor();
        NoctoFabricCore.LOGGER.info(
                "NoctoParallelEngine запущен (thermal-safe) | CPU-воркеров: {} (ядер: {}, instancesOnly={}) | I/O: Virtual Threads",
                threads, Runtime.getRuntime().availableProcessors(), NoctoParallelConfig.isParallelInstancesOnly()
        );
    }

    public static ExecutorService cpuPool() {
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
     * Выполняет чувствительное к главному потоку действие (например, changeDimension / телепорт между мирами)
     * немедленно на главном потоке либо ставит его в барьерную очередь сразу после завершения параллельного батча.
     */
    public static void runOnMainThreadBarrier(MinecraftServer server, Runnable action) {
        if (action == null) {
            return;
        }
        if (isDimensionWorkerThread()) {
            DEFERRED_MAIN_THREAD_ACTIONS.add(action);
        } else if (server != null && !server.isSameThread()) {
            server.execute(action);
        } else {
            action.run();
        }
    }

    /**
     * Решает, можно ли безопасно вынести тик данного измерения на отдельный поток CPU.
     * Overworld всегда остаётся на главном потоке. Пустые обычные измерения (0 игроков) также
     * тикают синхронно без пробуждения фоновых потоков, чтобы не провоцировать лишний Turbo Boost.
     */
    public static boolean shouldRunOffMainThread(ServerLevel level) {
        if (!NoctoParallelConfig.isParallelDimensionsEnabled() || level == null || cpuPool == null || cpuPool.isShutdown()) {
            return false;
        }
        if (level.dimension() == Level.OVERWORLD) {
            return false;
        }
        boolean isInstance = NoctoInstanceManager.isInstanceDimension(level.dimension());
        if (NoctoParallelConfig.isParallelInstancesOnly()) {
            return isInstance;
        }
        // Не будим фоновые ядра ради пустых Nether/End без игроков
        return isInstance || !level.players().isEmpty();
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
        if (!ACTIVE_DIM_TASKS.isEmpty()) {
            try {
                CompletableFuture.allOf(ACTIVE_DIM_TASKS.toArray(CompletableFuture[]::new)).join();
                lastBatchMicros = (System.nanoTime() - batchStartNs) / 1_000L;
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.error("Ошибка в параллельном тике измерения (переход на безопасный режим): {}", e.getMessage(), e);
            } finally {
                ACTIVE_DIM_TASKS.clear();
            }
        }
        drainDeferredMainThreadActions();
    }

    private static void drainDeferredMainThreadActions() {
        Runnable task;
        while ((task = DEFERRED_MAIN_THREAD_ACTIONS.poll()) != null) {
            try {
                task.run();
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.error("Ошибка выполнения барьерной задачи на главном потоке: {}", e.getMessage(), e);
            }
        }
    }

    public static long totalParallelDimensionTicks() {
        return TOTAL_PARALLEL_DIM_TICKS.get();
    }

    public static long lastBatchMicros() {
        return lastBatchMicros;
    }

    public static String telemetrySummary() {
        int threads = cpuPool != null ? configuredThreads : 0;
        int active = cpuPool != null ? cpuPool.getActiveCount() : 0;
        return "threads=" + threads + " (active=" + active + "), instancesOnly="
                + NoctoParallelConfig.isParallelInstancesOnly()
                + ", parallelDimTicks=" + TOTAL_PARALLEL_DIM_TICKS.get()
                + ", lastBatch=" + lastBatchMicros + "us";
    }

    public static synchronized void shutdown() {
        ACTIVE_DIM_TASKS.clear();
        DEFERRED_MAIN_THREAD_ACTIONS.clear();
        if (cpuPool != null) {
            cpuPool.shutdownNow();
            cpuPool = null;
        }
        if (ioPool != null) {
            ioPool.shutdownNow();
            ioPool = null;
        }
        configuredThreads = 0;
    }
}
