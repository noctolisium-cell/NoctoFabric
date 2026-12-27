package com.noctolisium.noctofabric.agent;

import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.DoubleSupplier;

/**
 * Рантайм-хуки, на которые ASM-трансформер NoctoAgent перенаправляет вызовы из байткода:
 * - синхронизированное серверное время (System.currentTimeMillis);
 * - быстрый/криптостойкий RNG (Math.random / Random.nextDouble, с возможностью подмены на Rust CSPRNG);
 * - защитная песочница (блокировка несанкционированного запуска внешних процессов из модов).
 */
public final class NoctoRuntimeHooks {
    private static volatile long timeOffsetMillis = 0L;
    private static volatile DoubleSupplier randomDoubleProvider = () -> ThreadLocalRandom.current().nextDouble();
    private static volatile boolean sandboxEnabled = Boolean.parseBoolean(
            System.getProperty("nocto.agent.sandbox", "true")
    );

    private static final AtomicLong TRANSFORMED_CLASSES = new AtomicLong();
    private static final AtomicLong TIME_REDIRECTS = new AtomicLong();
    private static final AtomicLong RANDOM_REDIRECTS = new AtomicLong();
    private static final AtomicLong BLOCKED_EXEC_CALLS = new AtomicLong();

    private NoctoRuntimeHooks() {}

    // --- Управление из nocto-core (например, при preLaunch / синхронизации с Rust) ---

    public static void setTimeOffsetMillis(long offsetMillis) {
        timeOffsetMillis = offsetMillis;
    }

    public static long getTimeOffsetMillis() {
        return timeOffsetMillis;
    }

    public static void setRandomDoubleProvider(DoubleSupplier provider) {
        if (provider != null) {
            randomDoubleProvider = provider;
        }
    }

    public static void setSandboxEnabled(boolean enabled) {
        sandboxEnabled = enabled;
    }

    public static boolean isSandboxEnabled() {
        return sandboxEnabled;
    }

    // --- Статистика работы агента ---

    static void recordTransformedClass() {
        TRANSFORMED_CLASSES.incrementAndGet();
    }

    static void recordTimeRedirect() {
        TIME_REDIRECTS.incrementAndGet();
    }

    static void recordRandomRedirect() {
        RANDOM_REDIRECTS.incrementAndGet();
    }

    public static long getTransformedClassesCount() {
        return TRANSFORMED_CLASSES.get();
    }

    public static long getTimeRedirectsCount() {
        return TIME_REDIRECTS.get();
    }

    public static long getRandomRedirectsCount() {
        return RANDOM_REDIRECTS.get();
    }

    public static long getBlockedExecCallsCount() {
        return BLOCKED_EXEC_CALLS.get();
    }

    // --- Целевые методы перенаправления (сигнатуры 1-в-1 совпадают со стеком перехваченных вызовов) ---

    public static long currentTimeMillis() {
        return System.currentTimeMillis() + timeOffsetMillis;
    }

    public static double randomDouble() {
        return randomDoubleProvider.getAsDouble();
    }

    /**
     * Перехват java.util.Random#nextDouble():
     * если экземпляр — базовый java.util.Random (не SecureRandom/подкласс с сидом мира),
     * отдаёт значение без contention через randomDoubleProvider.
     */
    public static double randomNextDouble(Random instance) {
        if (instance != null && instance.getClass() == Random.class) {
            return randomDoubleProvider.getAsDouble();
        }
        return instance != null ? instance.nextDouble() : randomDoubleProvider.getAsDouble();
    }

    public static Process guardedProcessStart(ProcessBuilder pb) throws IOException {
        if (sandboxEnabled) {
            BLOCKED_EXEC_CALLS.incrementAndGet();
            String cmd = pb != null && pb.command() != null ? String.join(" ", pb.command()) : "<unknown>";
            throw new SecurityException("[NoctoAgent Sandbox] Заблокирован ProcessBuilder.start() из кода мода: " + cmd);
        }
        return pb.start();
    }

    public static Process guardedRuntimeExec(Runtime rt, String command) throws IOException {
        if (sandboxEnabled) {
            BLOCKED_EXEC_CALLS.incrementAndGet();
            throw new SecurityException("[NoctoAgent Sandbox] Заблокирован Runtime.exec() из кода мода: " + command);
        }
        return rt.exec(new String[] { command });
    }

    public static Process guardedRuntimeExecArray(Runtime rt, String[] cmdarray) throws IOException {
        if (sandboxEnabled) {
            BLOCKED_EXEC_CALLS.incrementAndGet();
            String cmd = cmdarray != null ? Arrays.toString(cmdarray) : "<null>";
            throw new SecurityException("[NoctoAgent Sandbox] Заблокирован Runtime.exec(String[]) из кода мода: " + cmd);
        }
        return rt.exec(cmdarray);
    }
}
