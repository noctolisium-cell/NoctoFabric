package com.noctolisium.noctofabric.patch;

import com.noctolisium.noctofabric.patch.NoctoPatchSpec.PatchUnit;

import java.io.InputStream;
import java.lang.instrument.Instrumentation;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Точка управления движком NoctoPatch:
 * - сканирует config/noctofabric/patches/*.noctopatch и META-INF/noctopatches/*.noctopatch во всех модах;
 * - подключает NoctoPatchTransformer через Java Instrumentation (nocto-agent);
 * - поддерживает горячую перезагрузку (hot-reload) .noctopatch из конфига на лету без перезапуска игры.
 */
public final class NoctoPatchEngine {
    private static volatile Instrumentation activeInstrumentation;
    private static volatile boolean transformerInstalled = false;
    private static volatile boolean discoveredOnce = false;
    private static volatile Path gameDir = Path.of("").toAbsolutePath();

    private NoctoPatchEngine() {}

    /**
     * Запускается максимально рано из NoctoAgent.premain(...) ДО загрузки Minecraft.
     */
    public static synchronized void bootstrapFromAgent(Instrumentation inst) {
        activeInstrumentation = inst;
        gameDir = Path.of("").toAbsolutePath();
        discoverAll(gameDir);

        if (inst != null && !transformerInstalled) {
            inst.addTransformer(new NoctoPatchTransformer(), true);
            transformerInstalled = true;
            System.out.printf("[NoctoPatch] Движок байткод-патчей активен (Java 25 Class-File API) | загружено патчей: %d (целей: %d)%n",
                    NoctoPatchRegistry.allPatches().size(), NoctoPatchRegistry.allTargets().size());
        }
    }

    /**
     * Вызывается из preLaunch ядра, если агент не был подключён или нужно досканировать директорию игры.
     */
    public static synchronized void ensureDiscovered(Path detectedGameDir) {
        if (detectedGameDir != null) {
            gameDir = detectedGameDir.toAbsolutePath();
        }
        if (!discoveredOnce) {
            discoverAll(gameDir);
        }
    }

    public static synchronized int discoverAll(Path rootDir) {
        discoveredOnce = true;
        int loaded = 0;
        loaded += scanConfigPatches(rootDir.resolve("config").resolve("noctofabric").resolve("patches"));
        loaded += scanModJars(rootDir.resolve("mods"));
        loaded += scanModJars(rootDir.resolve("nocto-mods"));
        return loaded;
    }

    /**
     * Горячая перезагрузка всех config/noctofabric/patches/*.noctopatch с перетрансформацией уже загруженных классов.
     */
    public static synchronized ReloadResult reloadConfigPatches() {
        NoctoPatchRegistry.clearBySourcePrefix("config:");
        Path patchDir = gameDir.resolve("config").resolve("noctofabric").resolve("patches");
        int loaded = scanConfigPatches(patchDir);

        int retransformed = 0;
        Instrumentation inst = activeInstrumentation;
        if (inst != null && inst.isRetransformClassesSupported()) {
            Set<String> targets = NoctoPatchRegistry.allTargets();
            List<Class<?>> matching = new ArrayList<>();
            for (Class<?> loadedClass : inst.getAllLoadedClasses()) {
                if (!inst.isModifiableClass(loadedClass)) continue;
                String internal = loadedClass.getName().replace('.', '/');
                if (targets.contains(internal)) {
                    matching.add(loadedClass);
                }
            }
            if (!matching.isEmpty()) {
                try {
                    inst.retransformClasses(matching.toArray(new Class<?>[0]));
                    retransformed = matching.size();
                } catch (Throwable t) {
                    System.err.println("[NoctoPatch] Hot-reload retransform error: " + t.getMessage());
                }
            }
        }
        return new ReloadResult(loaded, retransformed, inst != null);
    }

    public record ReloadResult(int loadedPatches, int retransformedClasses, boolean agentActive) {}

    public static boolean isAgentActive() {
        return activeInstrumentation != null;
    }

    private static int scanConfigPatches(Path patchDir) {
        if (!Files.isDirectory(patchDir)) {
            return 0;
        }
        int count = 0;
        try (Stream<Path> stream = Files.list(patchDir)) {
            List<Path> files = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".noctopatch"))
                    .toList();
            for (Path file : files) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                List<PatchUnit> units = NoctoPatchFileParser.parse(content, "config:" + file.getFileName());
                for (PatchUnit u : units) {
                    NoctoPatchRegistry.register(u);
                    count++;
                }
            }
        } catch (Exception ex) {
            System.err.println("[NoctoPatch] Ошибка чтения " + patchDir + ": " + ex.getMessage());
        }
        return count;
    }

    private static int scanModJars(Path modsDir) {
        if (!Files.isDirectory(modsDir)) {
            return 0;
        }
        int count = 0;
        try (Stream<Path> stream = Files.list(modsDir)) {
            List<Path> jars = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".jar"))
                    .toList();
            for (Path jarPath : jars) {
                count += scanSingleJar(jarPath);
            }
        } catch (Exception ex) {
            System.err.println("[NoctoPatch] Ошибка сканирования JAR в " + modsDir + ": " + ex.getMessage());
        }
        return count;
    }

    private static int scanSingleJar(Path jarPath) {
        int count = 0;
        try (JarFile jar = new JarFile(jarPath.toFile())) {
            Enumeration<JarEntry> entries = jar.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                if ((name.startsWith("META-INF/noctopatches/") || !name.contains("/")) && name.endsWith(".noctopatch")) {
                    try (InputStream in = jar.getInputStream(entry)) {
                        String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                        String label = "jar:" + jarPath.getFileName() + "!" + name;
                        for (PatchUnit u : NoctoPatchFileParser.parse(content, label)) {
                            NoctoPatchRegistry.register(u);
                            count++;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return count;
    }
}
