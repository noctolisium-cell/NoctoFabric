package com.noctolisium.noctofabric.api.config;

/**
 * Публичная конфигурация многопоточного распараллеливания ядра по ядрам CPU.
 * По умолчанию включён безопасный режим: Overworld тикает на главном потоке,
 * а все временные инстанс-арены (NoctoInstanceLevel) и дополнительные измерения — параллельно на пуле ядер CPU.
 */
public final class NoctoParallelConfig {
    private static volatile boolean parallelDimensionsEnabled = true;
    private static volatile boolean parallelInstancesOnly = false; // false = все доп. измерения (Nether/End/инстансы), true = только инстансы
    private static volatile int workerThreads = Math.max(2, Runtime.getRuntime().availableProcessors() - 1);

    private NoctoParallelConfig() {}

    public static void setParallelDimensionsEnabled(boolean enabled) {
        parallelDimensionsEnabled = enabled;
    }

    public static void setParallelInstancesOnly(boolean instancesOnly) {
        parallelInstancesOnly = instancesOnly;
    }

    public static void setWorkerThreads(int threads) {
        workerThreads = Math.clamp(threads, 1, Math.max(1, Runtime.getRuntime().availableProcessors() * 2));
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
