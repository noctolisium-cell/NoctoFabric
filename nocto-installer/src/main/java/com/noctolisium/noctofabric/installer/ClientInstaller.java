package com.noctolisium.noctofabric.installer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Установщик клиентского профиля NoctoFabric (для официального лаунчера Minecraft и совместимых):
 * 1) Создаёт версию versions/noctofabric-<core>-<mc>/noctofabric-<core>-<mc>.json с флагом Java 25 FFM;
 * 2) Регистрирует профиль в launcher_profiles.json (с бэкапом);
 * 3) Раскладывает NoctoFabric-core.jar и опционально скачивает Fabric API в mods/.
 */
public final class ClientInstaller {
    private ClientInstaller() {}

    public static void install(
            Path minecraftDir,
            String mcVersion,
            String loaderVersion,
            boolean createProfile,
            boolean installCoreMod,
            boolean installFabricApi,
            Consumer<String> log
    ) throws IOException, InterruptedException {
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        String profileId = "noctofabric-" + defs.coreVersion() + "-" + mcVersion;

        log.accept("[Client] Папка игры: " + minecraftDir.toAbsolutePath());
        log.accept("[Client] Версия профиля: " + profileId + " (NoctoFabric Loader " + loaderVersion + ")");

        Path versionDir = minecraftDir.resolve("versions").resolve(profileId);
        Files.createDirectories(versionDir);

        Path modsDir = minecraftDir.resolve("mods");
        Files.createDirectories(modsDir);
        Path coreDir = minecraftDir.resolve("noctofabric-core");
        Files.createDirectories(coreDir);

        Path coreDest = coreDir.resolve("NoctoFabric-core.jar");
        Path agentDest = coreDir.resolve("nocto-agent.jar");

        if (installCoreMod) {
            removeOldCoreJars(modsDir);
            removeOldCoreJars(coreDir);
            InstallerMeta.extractBundledJar("/bundled/nocto-core.jar", coreDest);
            InstallerMeta.extractBundledJar("/bundled/nocto-agent.jar", agentDest);
            log.accept("[Client] Установлено ядро (вне mods/): " + coreDest);
            log.accept("[Client] Установлен JVM-агент (nocto-patch): " + agentDest);
            installBundledNoctoApi(modsDir, defs, "Client", log);
        }

        Map<String, Object> profileJson = loadOrBuildProfileJson(mcVersion, loaderVersion, profileId, installCoreMod ? coreDest : null, installCoreMod ? agentDest : null, log);
        Path versionJsonPath = versionDir.resolve(profileId + ".json");
        Files.writeString(versionJsonPath, MinimalJson.stringify(profileJson), StandardCharsets.UTF_8);
        log.accept("[Client] Записан манифест версии: " + versionJsonPath);

        if (createProfile) {
            updateLauncherProfiles(minecraftDir, profileId, mcVersion, defs.coreVersion(), log);
        }

        if (installFabricApi) {
            installFabricApiJar(modsDir, mcVersion, defs.fabricApiVersion(), log);
        }

        log.accept("[Client] Готово! Папка mods/ осталась чистой — ядро грузится из noctofabric-core/.");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> loadOrBuildProfileJson(
            String mcVersion,
            String loaderVersion,
            String profileId,
            Path coreJar,
            Path agentJar,
            Consumer<String> log
    ) {
        Map<String, Object> json;
        try {
            log.accept("[Client] Загрузка профиля Fabric Meta для " + mcVersion + " / " + loaderVersion + "...");
            String raw = InstallerMeta.fetchFabricProfileJson(mcVersion, loaderVersion);
            json = MinimalJson.parseObject(raw);
        } catch (Exception e) {
            log.accept("[Client] Сеть недоступна (" + e.getMessage() + "), создаю офлайн-профиль...");
            json = buildOfflineProfile(mcVersion, loaderVersion);
        }

        json.put("id", profileId);
        json.put("inheritsFrom", mcVersion);

        // Добавляем --enable-native-access=ALL-UNNAMED + -javaagent + -Dfabric.addMods (ядро грузится вне mods/)
        Map<String, Object> arguments = (Map<String, Object>) json.computeIfAbsent("arguments", _ -> new LinkedHashMap<>());
        List<Object> jvmArgs = (List<Object>) arguments.computeIfAbsent("jvm", _ -> new ArrayList<>());
        if (!jvmArgs.contains("--enable-native-access=ALL-UNNAMED")) {
            jvmArgs.add("--enable-native-access=ALL-UNNAMED");
        }
        if (agentJar != null) {
            String agentFlag = "-javaagent:" + agentJar.toAbsolutePath();
            if (!jvmArgs.contains(agentFlag)) {
                jvmArgs.add(agentFlag);
            }
        }
        if (coreJar != null) {
            String addModsFlag = "-Dfabric.addMods=" + coreJar.toAbsolutePath();
            if (!jvmArgs.contains(addModsFlag)) {
                jvmArgs.add(addModsFlag);
            }
        }
        return json;
    }

    private static Map<String, Object> buildOfflineProfile(String mcVersion, String loaderVersion) {
        Map<String, Object> root = new LinkedHashMap<>();
        String now = Instant.now().toString();
        root.put("id", "noctofabric-" + mcVersion);
        root.put("inheritsFrom", mcVersion);
        root.put("releaseTime", now);
        root.put("time", now);
        root.put("type", "release");
        root.put("mainClass", "net.fabricmc.loader.impl.launch.knot.KnotClient");

        Map<String, Object> arguments = new LinkedHashMap<>();
        arguments.put("game", new ArrayList<>());
        List<Object> jvm = new ArrayList<>();
        jvm.add("-DFabricMcEmu=net.minecraft.client.main.Main");
        jvm.add("--enable-native-access=ALL-UNNAMED");
        arguments.put("jvm", jvm);
        root.put("arguments", arguments);

        List<Object> libs = new ArrayList<>();
        Map<String, Object> loaderLib = new LinkedHashMap<>();
        loaderLib.put("name", "net.fabricmc:fabric-loader:" + loaderVersion);
        loaderLib.put("url", "https://maven.fabricmc.net/");
        libs.add(loaderLib);
        root.put("libraries", libs);
        return root;
    }

    @SuppressWarnings("unchecked")
    private static void updateLauncherProfiles(
            Path minecraftDir,
            String profileId,
            String mcVersion,
            String coreVersion,
            Consumer<String> log
    ) throws IOException {
        Path profilesPath = minecraftDir.resolve("launcher_profiles.json");
        Map<String, Object> root;
        if (Files.exists(profilesPath)) {
            Files.copy(profilesPath, minecraftDir.resolve("launcher_profiles.json.bak"), StandardCopyOption.REPLACE_EXISTING);
            root = MinimalJson.parseObject(Files.readString(profilesPath, StandardCharsets.UTF_8));
        } else {
            root = new LinkedHashMap<>();
            root.put("profiles", new LinkedHashMap<>());
            root.put("version", 3);
        }

        Map<String, Object> profiles = (Map<String, Object>) root.computeIfAbsent("profiles", _ -> new LinkedHashMap<>());
        String key = "noctofabric-" + mcVersion;
        Map<String, Object> entry = new LinkedHashMap<>();
        String now = Instant.now().toString();
        entry.put("created", now);
        entry.put("lastUsed", now);
        entry.put("lastVersionId", profileId);
        entry.put("name", "NoctoFabric " + mcVersion + " (" + coreVersion + ")");
        entry.put("type", "custom");
        entry.put("javaArgs", "--enable-native-access=ALL-UNNAMED -Xmx4G");
        profiles.put(key, entry);

        Files.writeString(profilesPath, MinimalJson.stringify(root), StandardCharsets.UTF_8);
        log.accept("[Client] Профиль добавлен в launcher_profiles.json (создан бэкап .bak)");
    }

    public static void installFabricApiJar(
            Path modsDir,
            String mcVersion,
            String fallbackApiVersion,
            Consumer<String> log
    ) {
        try {
            InstallerMeta.ModrinthFileInfo mr = InstallerMeta.resolveFabricApiOnModrinth(mcVersion);
            if (mr != null && !mr.downloadUrl().isBlank()) {
                Path dest = modsDir.resolve(mr.filename());
                if (Files.exists(dest)) {
                    log.accept("[Fabric API] Уже установлен: " + mr.filename());
                    return;
                }
                log.accept("[Fabric API] Скачивание " + mr.filename() + " с Modrinth...");
                InstallerMeta.downloadFile(mr.downloadUrl(), dest);
                log.accept("[Fabric API] Установлен: " + mr.filename());
                return;
            }
            if (mcVersion.equals(InstallerMeta.defaults().minecraftVersion())) {
                String filename = "fabric-api-" + fallbackApiVersion + ".jar";
                Path dest = modsDir.resolve(filename);
                if (!Files.exists(dest)) {
                    log.accept("[Fabric API] Скачивание " + filename + " с Fabric Maven...");
                    InstallerMeta.downloadFile(InstallerMeta.fabricApiMavenUrl(fallbackApiVersion), dest);
                    log.accept("[Fabric API] Установлен: " + filename);
                }
            } else {
                log.accept("[Fabric API] Не удалось автоматически подобрать версию для " + mcVersion + " — скачай вручную на Modrinth.");
            }
        } catch (Exception e) {
            log.accept("[Fabric API] Пропущено (ошибка сети: " + e.getMessage() + ")");
        }
    }

    public static void installBundledNoctoApi(
            Path modsDir,
            InstallerMeta.BundledDefaults defs,
            String logPrefix,
            Consumer<String> log
    ) throws IOException {
        byte[] apiBytes = InstallerMeta.readBundledBytesIfPresent("/bundled/nocto-fabric-api.jar");
        if (apiBytes != null && apiBytes.length > 0) {
            Path apiDest = modsDir.resolve("NoctoFabricAPI-" + defs.noctoApiVersion() + ".jar");
            Files.write(apiDest, apiBytes);
            log.accept("[" + logPrefix + "] Установлена библиотека NoctoFabricAPI: " + apiDest);
        } else {
            log.accept("[" + logPrefix + "] ВНИМАНИЕ: встроенный NoctoFabricAPI не найден в установщике.");
        }
    }

    public static void removeOldCoreJars(Path modsDir) {
        try (var stream = Files.list(modsDir)) {
            stream.filter(p -> {
                String name = p.getFileName().toString().toLowerCase();
                return name.endsWith(".jar")
                        && (name.startsWith("noctofabric-core-") || name.startsWith("noctofabricapi-"));
            }).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }
}
