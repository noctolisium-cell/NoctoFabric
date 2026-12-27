package com.noctolisium.noctofabric.agent;

import com.noctolisium.noctofabric.patch.NoctoPatchEngine;

import java.lang.instrument.Instrumentation;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.stream.Collectors;

/**
 * Ранний JVM-агент NoctoFabric (-javaagent:nocto-agent.jar).
 * Запускается ДО старта Fabric Loader и Minecraft 26.4.1.
 * Управляется системными флагами:
 *   -Dnocto.agent.redirectTime=true|false
 *   -Dnocto.agent.redirectRandom=true|false
 *   -Dnocto.agent.sandbox=true|false
 */
public final class NoctoAgent {
    private static volatile Instrumentation instrumentation;

    public static void premain(String agentArgs, Instrumentation inst) {
        instrumentation = inst;
        logMemoryProfile();

        boolean redirectTime = Boolean.parseBoolean(System.getProperty("nocto.agent.redirectTime", "true"));
        boolean redirectRandom = Boolean.parseBoolean(System.getProperty("nocto.agent.redirectRandom", "true"));
        boolean sandbox = Boolean.parseBoolean(System.getProperty("nocto.agent.sandbox", "true"));
        NoctoRuntimeHooks.setSandboxEnabled(sandbox);

        NoctoPatchEngine.bootstrapFromAgent(inst);
        inst.addTransformer(new NoctoBytecodeTransformer(redirectTime, redirectRandom, sandbox), true);
        System.out.printf(
                "[NoctoAgent] Активен до старта Fabric Loader | redirectTime=%s | redirectRandom=%s | sandbox=%s%n",
                redirectTime, redirectRandom, sandbox
        );
    }

    public static Instrumentation getInstrumentation() {
        return instrumentation;
    }

    private static void logMemoryProfile() {
        String gcs = ManagementFactory.getGarbageCollectorMXBeans().stream()
                .map(GarbageCollectorMXBean::getName)
                .collect(Collectors.joining(", "));
        long maxMb = Runtime.getRuntime().maxMemory() / (1024 * 1024);
        System.out.printf("[NoctoAgent] JVM: %s | Max Heap: %d MB | Активные GC: [%s]%n",
                System.getProperty("java.version"), maxMb, gcs);
    }
}
