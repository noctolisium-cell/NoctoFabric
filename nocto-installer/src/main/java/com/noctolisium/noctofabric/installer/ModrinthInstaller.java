package com.noctolisium.noctofabric.installer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Интеграция установщика NoctoFabric с Modrinth App:
 * 1) Экспорт готового .mrpack-архива (modrinth.index.json + Fabric Loader + Fabric API + overrides/mods/NoctoFabric-core.jar)
 *    для импорта в Modrinth App в 1 клик (Create Instance -> From file);
 * 2) Прямая установка NoctoFabric-core (+ опционально Fabric API) в существующий профиль Modrinth App
 *    (%APPDATA%\ModrinthApp\profiles\<ProfileName>).
 */
public final class ModrinthInstaller {
    private ModrinthInstaller() {}

    /**
     * Возвращает список существующих профилей Modrinth App в указанной папке profiles.
     */
    public static List<String> listProfiles(Path modrinthProfilesDir) {
        List<String> result = new ArrayList<>();
        if (modrinthProfilesDir == null || !Files.isDirectory(modrinthProfilesDir)) {
            return result;
        }
        try (var stream = Files.list(modrinthProfilesDir)) {
            stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted(String.CASE_INSENSITIVE_ORDER)
                    .forEach(result::add);
        } catch (IOException ignored) {
        }
        return result;
    }

    /**
     * Прямая установка NoctoFabric-core в существующий профиль Modrinth App.
     */
    public static void installIntoProfile(
            Path profileDir,
            String mcVersion,
            boolean installFabricApi,
            Consumer<String> log
    ) throws IOException {
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        if (!Files.isDirectory(profileDir)) {
            throw new IOException("Папка профиля Modrinth не найдена: " + profileDir);
        }

        Path modsDir = profileDir.resolve("mods");
        Files.createDirectories(modsDir);
        ClientInstaller.removeOldCoreJars(modsDir);

        Path coreDest = modsDir.resolve("NoctoFabric-core-" + defs.coreVersion() + ".jar");
        InstallerMeta.extractBundledJar("/bundled/nocto-core.jar", coreDest);
        log.accept("[Modrinth] Установлено ядро в профиль: " + coreDest);
        ClientInstaller.installBundledNoctoApi(modsDir, defs, "Modrinth", log);

        if (installFabricApi) {
            ClientInstaller.installFabricApiJar(modsDir, mcVersion, defs.fabricApiVersion(), log);
        }

        log.accept("[Modrinth] Готово! Открой профиль в Modrinth App и запускай игру.");
        log.accept("[Modrinth] Совет: в настройках Java профиля можно добавить флаг: --enable-native-access=ALL-UNNAMED");
    }

    /**
     * Генерирует готовый .mrpack-файл для импорта в Modrinth App (From file -> NoctoFabric-*.mrpack).
     */
    public static Path exportMrpack(
            Path outputFile,
            String mcVersion,
            String loaderVersion,
            boolean includeFabricApi,
            Consumer<String> log
    ) throws IOException {
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        if (outputFile.getParent() != null) {
            Files.createDirectories(outputFile.getParent());
        }

        log.accept("[Modrinth .mrpack] Сборка пакета для MC " + mcVersion + " + NoctoFabric Loader " + loaderVersion + "...");

        Map<String, Object> index = new LinkedHashMap<>();
        index.put("formatVersion", 1);
        index.put("game", "minecraft");
        index.put("versionId", defs.coreVersion() + "+mc" + mcVersion);
        index.put("name", "NoctoFabric " + defs.coreVersion() + " (MC " + mcVersion + ")");
        index.put("summary", "NoctoFabric Core (Rust FFM + Endfield Combat + 4-Hero Party + 100% Keyboard + Spatial Zones)");

        List<Object> files = new ArrayList<>();
        if (includeFabricApi) {
            log.accept("[Modrinth .mrpack] Поиск актуального Fabric API на Modrinth API...");
            InstallerMeta.ModrinthFileInfo api = InstallerMeta.resolveFabricApiOnModrinth(mcVersion);
            if (api != null && !api.sha1().isEmpty() && !api.sha512().isEmpty()) {
                Map<String, Object> fileEntry = new LinkedHashMap<>();
                fileEntry.put("path", "mods/" + api.filename());
                Map<String, Object> hashes = new LinkedHashMap<>();
                hashes.put("sha1", api.sha1());
                hashes.put("sha512", api.sha512());
                fileEntry.put("hashes", hashes);
                Map<String, Object> env = new LinkedHashMap<>();
                env.put("client", "required");
                env.put("server", "required");
                fileEntry.put("env", env);
                fileEntry.put("downloads", List.of(api.downloadUrl()));
                fileEntry.put("fileSize", api.fileSize());
                files.add(fileEntry);
                log.accept("[Modrinth .mrpack] Добавлен Fabric API: " + api.filename());
            } else {
                log.accept("[Modrinth .mrpack] Fabric API не найден через API — Modrinth предложит докачать его или можно добавить вручную.");
            }
        }
        index.put("files", files);

        Map<String, Object> deps = new LinkedHashMap<>();
        deps.put("minecraft", mcVersion);
        deps.put("fabric-loader", loaderVersion);
        index.put("dependencies", deps);

        byte[] coreBytes = InstallerMeta.readBundledBytes("/bundled/nocto-core.jar");
        byte[] apiBytes = InstallerMeta.readBundledBytesIfPresent("/bundled/nocto-fabric-api.jar");
        String indexJson = MinimalJson.stringify(index);

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outputFile))) {
            zos.putNextEntry(new ZipEntry("modrinth.index.json"));
            zos.write(indexJson.getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();

            String coreEntryPath = "overrides/mods/NoctoFabric-core-" + defs.coreVersion() + ".jar";
            zos.putNextEntry(new ZipEntry(coreEntryPath));
            zos.write(coreBytes);
            zos.closeEntry();
            log.accept("[Modrinth .mrpack] Добавлено ядро: NoctoFabric-core-" + defs.coreVersion() + ".jar");

            if (apiBytes != null && apiBytes.length > 0) {
                String apiEntryPath = "overrides/mods/NoctoFabricAPI-" + defs.noctoApiVersion() + ".jar";
                zos.putNextEntry(new ZipEntry(apiEntryPath));
                zos.write(apiBytes);
                zos.closeEntry();
                log.accept("[Modrinth .mrpack] Добавлена библиотека: NoctoFabricAPI-" + defs.noctoApiVersion() + ".jar");
            }
        }

        log.accept("[Modrinth .mrpack] Готово! Файл создан: " + outputFile.toAbsolutePath());
        log.accept("[Modrinth .mrpack] В Modrinth App: нажми '+ Create new instance' -> 'From file' и выбери этот .mrpack.");
        return outputFile;
    }
}
