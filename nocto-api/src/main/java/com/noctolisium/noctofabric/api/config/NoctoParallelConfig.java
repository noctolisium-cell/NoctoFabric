package com.noctolisium.noctofabric.api.config;

/**
 * Публичная конфигурация многопоточного распараллеливания ядра по ядрам CPU.
 * По умолчанию включён безопасный режим: Overworld тикает на главном потоке,
 * а все временные инстанс-арены (NoctoInstanceLevel) и дополнительные измерения — параллельно на пуле ядер CPU.
 */
public final class NoctoParallelConfig {
    private static volatile boolean parallelDimensionsEnabled = true;
    private static volatile boolean parallelInstancesOnly = true; // true = только инстансы (безопасно для порталов и температур Intel 12-14 Gen)
    private static volatile int workerThreads = computeSafeDefaultThreads();

    private NoctoParallelConfig() {}

    /**
     * Безопасный автоподбор потоков: 2..4 воркера вместо (availableProcessors - 1),
     * чтобы не будить 20-32 логических ядра (P+E) на Intel 12-14 Gen и не загонять CPU в PL2/100°C.
     */
    public static int computeSafeDefaultThreads() {
        int cpus = Math.max(1, Runtime.getRuntime().availableProcessors());
        return Math.clamp(cpus / 4, 2, 4);
    }

    public static void setParallelDimensionsEnabled(boolean enabled) {
        parallelDimensionsEnabled = enabled;
    }

    public static void setParallelInstancesOnly(boolean instancesOnly) {
        parallelInstancesOnly = instancesOnly;
    }

    public static void setWorkerThreads(int threads) {
        int maxAllowed = Math.max(2, Runtime.getRuntime().availableProcessors());
        workerThreads = Math.clamp(threads, 1, maxAllowed);
    }

    public static boolean isParallelDimensionsEnabled() {
        return parallelDimensionsEnabled;
    }

    public static boolean isParallelInstancesOnly() {
        return parallelInstancesOnly;
    }

    public static int workerThreads() {
        return workerThreads;
    }
}
