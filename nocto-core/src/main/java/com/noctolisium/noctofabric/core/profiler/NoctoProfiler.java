package com.noctolisium.noctofabric.core.profiler;

import com.noctolisium.noctofabric.core.threading.NoctoParallelEngine;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Лёгкий встроенный профилировщик серверного MSPT/TPS (NoctoProfiler):
 * - хранит кольцевой буфер последних 100 тиков (5 сек) без аллокаций в горячем цикле;
 * - считает средний MSPT, P95, пиковый MSPT и TPS;
 * - отслеживает нагрузку по каждому измерению (средний/пиковый MSPT, число игроков, загруженные чанки).
 */
public final class NoctoProfiler {
    private static final int WINDOW_SIZE = 100;
    private static final long[] TICK_SAMPLES_NANOS = new long[WINDOW_SIZE];
    private static final AtomicInteger WRITE_INDEX = new AtomicInteger(0);
    private static final AtomicLong TOTAL_TICKS = new AtomicLong(0);
    private static volatile long currentTickStartNanos = 0L;

    private static final Map<String, DimWindow> DIMENSION_WINDOWS = new ConcurrentHashMap<>();

    private NoctoProfiler() {}

    public static void onServerTickStart() {
        currentTickStartNanos = System.nanoTime();
    }

    public static void onServerTickEnd() {
        long start = currentTickStartNanos;
        if (start <= 0L) {
            return;
        }
        long elapsed = Math.max(0L, System.nanoTime() - start);
        int idx = Math.floorMod(WRITE_INDEX.getAndIncrement(), WINDOW_SIZE);
        TICK_SAMPLES_NANOS[idx] = elapsed;
        TOTAL_TICKS.incrementAndGet();
    }

    public static void recordDimensionTick(ServerLevel level, long elapsedNanos) {
        if (level == null) {
            return;
        }
        String dimId = level.dimension().identifier().toString();
        DimWindow win = DIMENSION_WINDOWS.computeIfAbsent(dimId, _ -> new DimWindow());
        win.record(elapsedNanos);
    }

    public static void clearAll() {
        Arrays.fill(TICK_SAMPLES_NANOS, 0L);
        WRITE_INDEX.set(0);
        TOTAL_TICKS.set(0);
        DIMENSION_WINDOWS.clear();
    }

    public static ProfileSnapshot snapshot(MinecraftServer server) {
        int count = (int) Math.min(WINDOW_SIZE, TOTAL_TICKS.get());
        if (count <= 0) {
            return new ProfileSnapshot(0.0, 0.0, 0.0, 20.0, List.of());
        }

        long[] copy = new long[count];
        System.arraycopy(TICK_SAMPLES_NANOS, 0, copy, 0, count);
        Arrays.sort(copy);

        long sum = 0L;
        for (long v : copy) {
            sum += v;
        }
        double avgMs = (sum / (double) count) / 1_000_000.0;
        double p95Ms = copy[(int) Math.min(count - 1, Math.floor(count * 0.95))] / 1_000_000.0;
        double maxMs = copy[count - 1] / 1_000_000.0;
        double tps = avgMs <= 50.0 ? 20.0 : Math.max(0.1, 1000.0 / avgMs);

        List<DimensionReport> dims = new ArrayList<>();
        if (server != null) {
            for (ServerLevel level : server.getAllLevels()) {
                String id = level.dimension().identifier().toString();
                DimWindow win = DIMENSION_WINDOWS.get(id);
                double dAvg = win != null ? win.avgMs() : 0.0;
                double dMax = win != null ? win.maxMs() : 0.0;
                int loadedChunks = level.getChunkSource().getLoadedChunksCount();
                int players = level.players().size();
                dims.add(new DimensionReport(id, dAvg, dMax, players, loadedChunks));
            }
            dims.sort(Comparator.comparingDouble(DimensionReport::avgMs).reversed());
        }

        return new ProfileSnapshot(avgMs, p95Ms, maxMs, tps, dims);
    }

    public static String formatReport(MinecraftServer server) {
        ProfileSnapshot snap = snapshot(server);
        StringBuilder sb = new StringBuilder();
        sb.append(String.format(
                Locale.ROOT,
                "[NoctoProfiler] TPS: %.2f | MSPT avg: %.2f ms | p95: %.2f ms | max: %.2f ms | Parallel: %s",
                snap.tps(), snap.avgMs(), snap.p95Ms(), snap.maxMs(), NoctoParallelEngine.telemetrySummary()
        ));
        for (DimensionReport d : snap.dimensions()) {
            sb.append(String.format(
                    Locale.ROOT,
                    "\n  - %s: avg %.2f ms (max %.2f ms) | players=%d | chunks=%d",
                    d.dimensionId(), d.avgMs(), d.maxMs(), d.players(), d.loadedChunks()
            ));
        }
        return sb.toString();
    }

    public record ProfileSnapshot(
            double avgMs,
            double p95Ms,
            double maxMs,
            double tps,
            List<DimensionReport> dimensions
    ) {}

    public record DimensionReport(
            String dimensionId,
            double avgMs,
            double maxMs,
            int players,
            int loadedChunks
    ) {}

    private static final class DimWindow {
        private final long[] samples = new long[WINDOW_SIZE];
        private int idx = 0;
        private int count = 0;

        synchronized void record(long nanos) {
            samples[idx] = Math.max(0L, nanos);
            idx = (idx + 1) % WINDOW_SIZE;
            if (count < WINDOW_SIZE) {
                count++;
            }
        }

        synchronized double avgMs() {
            if (count == 0) {
                return 0.0;
            }
            long sum = 0L;
            for (int i = 0; i < count; i++) {
                sum += samples[i];
            }
            return (sum / (double) count) / 1_000_000.0;
        }

        synchronized double maxMs() {
            long max = 0L;
            for (int i = 0; i < count; i++) {
                if (samples[i] > max) {
                    max = samples[i];
                }
            }
            return max / 1_000_000.0;
        }
    }
}
