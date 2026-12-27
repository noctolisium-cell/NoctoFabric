package com.noctolisium.noctofabric.bootstrap;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.stream.Stream;

/**
 * Универсальный серверный bootstrap-лаунчер NoctoFabric (java -jar nocto-bootstrap.jar).
 * Автоматически:
 *  1) Проверяет Java 25+;
 *  2) Создаёт/читает nocto-bootstrap.properties;
 *  3) Выставляет оптимальные флаги памяти Java 25 (CompactObjectHeaders + ZGC Uncommit + FFM native access);
 *  4) Подключает -javaagent:nocto-agent.jar (если найден);
 *  5) Запускает Fabric-сервер с пробросом консоли (inheritIO) и корректным завершением по Ctrl+C / SIGTERM.
 */
public final class NoctoServerBootstrap {

    private static final String CONFIG_FILE = "nocto-bootstrap.properties";

    private static final String DEFAULT_CONFIG = """
            # Настройки универсального серверного лаунчера NoctoFabric
            # Запуск: java -jar nocto-bootstrap.jar [доп. аргументы сервера]

            # Лимиты кучи JVM (при ZGC + Uncommit незанятая память возвращается обратно ОС)
            memory.min=1G
            memory.max=6G

            # Профиль сборщика мусора: zgc (рекомендуется) | shenandoah | g1
            gc.profile=zgc
            gc.uncommit_delay_seconds=15

            # Java 25 Project Lilliput: сжимает заголовки объектов с 12-16 байт до 8 байт (-15..25% ОЗУ)
            jvm.compact_object_headers=true

            # Разрешить Java 25 FFM API прямой доступ к нативному Rust-ядру (nocto_core.dll / .so)
            jvm.enable_native_access=true

            # Дополнительные флаги JVM (через пробел, опционально)
            jvm.extra_args=

            # Путь к JVM-агенту и серверному JAR Fabric (если пусто — автопоиск в текущей папке)
            agent.jar=nocto-agent.jar
            native.path=
            server.jar=fabric-server-launch.jar
            server.args=nogui
            """;

    public static void main(String[] args) throws Exception {
        int javaFeature = Runtime.version().feature();
        if (javaFeature < 25) {
            System.err.printf(
                    "[NoctoBootstrap] ОШИБКА: Требуется Java 25+, обнаружена Java %d (%s).%n",
                    javaFeature, System.getProperty("java.version")
            );
            System.exit(1);
        }

        Path workDir = Path.of("").toAbsolutePath().normalize();
        Properties cfg = loadOrCreateConfig(workDir.resolve(CONFIG_FILE));

        Path serverJar = resolveServerJar(workDir, cfg.getProperty("server.jar", "fabric-server-launch.jar").trim());
        if (serverJar == null) {
            System.err.println("[NoctoBootstrap] ОШИБКА: Не найден JAR Fabric-сервера (fabric-server-launch.jar / server.jar).");
            System.err.println("[NoctoBootstrap] Укажите точный путь в " + CONFIG_FILE + " -> server.jar=...");
            System.exit(2);
        }

        Path agentJar = resolveAgentJar(workDir, cfg.getProperty("agent.jar", "nocto-agent.jar").trim());
        String javaBin = resolveJavaExecutable();

        List<String> cmd = new ArrayList<>();
        cmd.add(javaBin);

        // 1. Память кучи
        String minMem = cfg.getProperty("memory.min", "1G").trim();
        String maxMem = cfg.getProperty("memory.max", "6G").trim();
        if (!minMem.isEmpty()) {
            cmd.add("-Xms" + minMem);
        }
        if (!maxMem.isEmpty()) {
            cmd.add("-Xmx" + maxMem);
        }

        // 2. Компактные заголовки объектов (Java 25 Lilliput)
        if (Boolean.parseBoolean(cfg.getProperty("jvm.compact_object_headers", "true"))) {
            cmd.add("-XX:+UseCompactObjectHeaders");
        }

        // 3. Сборщик мусора с возвратом памяти ОС
        String gcProfile = cfg.getProperty("gc.profile", "zgc").trim().toLowerCase();
        String uncommitDelay = cfg.getProperty("gc.uncommit_delay_seconds", "15").trim();
        switch (gcProfile) {
            case "shenandoah" -> {
                cmd.add("-XX:+UseShenandoahGC");
                cmd.add("-XX:+ShenandoahUncommit");
                cmd.add("-XX:ShenandoahUncommitDelay=" + (parsePositiveInt(uncommitDelay, 15) * 1000));
            }
            case "g1" -> {
                cmd.add("-XX:+UseG1GC");
                cmd.add("-XX:MaxGCPauseMillis=30");
                cmd.add("-XX:G1PeriodicGCInterval=30000");
            }
            default -> {
                cmd.add("-XX:+UseZGC");
                cmd.add("-XX:+ZUncommit");
                cmd.add("-XX:ZUncommitDelay=" + parsePositiveInt(uncommitDelay, 15));
            }
        }

        // 4. Доступ Java 25 FFM API к нативному Rust-ядру
        if (Boolean.parseBoolean(cfg.getProperty("jvm.enable_native_access", "true"))) {
            cmd.add("--enable-native-access=ALL-UNNAMED");
        }

        // 5. Подключение JVM-агента NoctoAgent
        if (agentJar != null) {
            cmd.add("-javaagent:" + agentJar.toAbsolutePath());
        } else {
            System.out.println("[NoctoBootstrap] Предупреждение: nocto-agent.jar не найден, запуск без JVM-агента.");
        }

        // 6. Явный путь к нативной Rust-библиотеке (если задан)
        String nativePath = cfg.getProperty("native.path", "").trim();
        if (!nativePath.isEmpty()) {
            cmd.add("-Dnocto.native.path=" + nativePath);
        }

        // 7. Пользовательские флаги JVM
        String extraArgs = cfg.getProperty("jvm.extra_args", "").trim();
        if (!extraArgs.isEmpty()) {
            cmd.addAll(Arrays.asList(extraArgs.split("\\s+")));
        }

        // 8. Запуск самого Fabric-сервера
        cmd.add("-jar");
        cmd.add(serverJar.toAbsolutePath().toString());

        String defaultServerArgs = cfg.getProperty("server.args", "nogui").trim();
        if (args.length > 0) {
            cmd.addAll(Arrays.asList(args));
        } else if (!defaultServerArgs.isEmpty()) {
            cmd.addAll(Arrays.asList(defaultServerArgs.split("\\s+")));
        }

        System.out.println("[NoctoBootstrap] Запуск сервера NoctoFabric:");
        System.out.println("  " + String.join(" ", cmd));

        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(workDir.toFile());
        pb.inheritIO();

        Process child = pb.start();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (child.isAlive()) {
                child.destroy();
            }
        }, "NoctoBootstrap-Shutdown"));

        int exitCode = child.waitFor();
        System.exit(exitCode);
    }

    private static Properties loadOrCreateConfig(Path path) throws IOException {
        if (!Files.exists(path)) {
            Files.writeString(path, DEFAULT_CONFIG, StandardCharsets.UTF_8);
            System.out.println("[NoctoBootstrap] Создан файл конфигурации: " + path.getFileName());
        }
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(path)) {
            props.load(in);
        }
        return props;
    }

    private static String resolveJavaExecutable() {
        return ProcessHandle.current().info().command().orElseGet(() -> {
            String bin = System.getProperty("os.name", "").toLowerCase().contains("win") ? "java.exe" : "java";
            return Path.of(System.getProperty("java.home"), "bin", bin).toString();
        });
    }

    private static Path resolveServerJar(Path workDir, String configured) {
        if (!configured.isEmpty()) {
            Path p = workDir.resolve(configured);
            if (Files.exists(p)) {
                return p;
            }
        }
        String[] fallbacks = {"fabric-server-launch.jar", "server.jar"};
        for (String name : fallbacks) {
            Path p = workDir.resolve(name);
            if (Files.exists(p)) {
                return p;
            }
        }
        try (Stream<Path> files = Files.list(workDir)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        return n.startsWith("fabric-server") && n.endsWith(".jar");
                    })
                    .findFirst()
                    .orElse(null);
        } catch (IOException e) {
            return null;
        }
    }

    private static Path resolveAgentJar(Path workDir, String configured) {
        if (!configured.isEmpty()) {
            Path p = workDir.resolve(configured);
            if (Files.exists(p)) {
                return p;
            }
        }
        Path[] candidates = {
                workDir.resolve("nocto-agent.jar"),
                workDir.resolve("libraries").resolve("nocto-agent.jar"),
                workDir.resolve("mods").resolve("nocto-agent.jar")
        };
        for (Path p : candidates) {
            if (Files.exists(p)) {
                return p;
            }
        }
        return null;
    }

    private static int parsePositiveInt(String val, int fallback) {
        try {
            int parsed = Integer.parseInt(val);
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
