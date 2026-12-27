package com.noctolisium.noctofabric.installer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Установщик выделенного сервера NoctoFabric:
 * 1) Скачивает официальный Fabric Server Launcher (fabric-server-launch.jar);
 * 2) Раскладывает NoctoFabric-core.jar (mods/), nocto-agent.jar и nocto-bootstrap.jar;
 * 3) Опционально скачивает Fabric API в mods/;
 * 4) Генерирует start-server.bat (Windows CMD с автопоиском JDK 25) и start-server.sh (Linux/macOS).
 */
public final class ServerInstaller {
    private ServerInstaller() {}

    public static void install(
            Path serverDir,
            String mcVersion,
            String loaderVersion,
            boolean downloadFabricLauncher,
            boolean installCoreStack,
            boolean installFabricApi,
            boolean generateStartScripts,
            Consumer<String> log
    ) throws IOException, InterruptedException {
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        Files.createDirectories(serverDir);
        Path modsDir = serverDir.resolve("mods");
        Files.createDirectories(modsDir);

        log.accept("[Server] Папка сервера: " + serverDir.toAbsolutePath());

        if (downloadFabricLauncher) {
            String url = InstallerMeta.fabricServerLauncherUrl(mcVersion, loaderVersion);
            Path launcherJar = serverDir.resolve("fabric-server-launch.jar");
            log.accept("[Server] Скачивание Fabric Server Launcher (" + mcVersion + " / " + loaderVersion + ")...");
            InstallerMeta.downloadFile(url, launcherJar);
            log.accept("[Server] Скачан: " + launcherJar.getFileName());
        }

        if (installCoreStack) {
            Path coreDir = serverDir.resolve("core");
            Files.createDirectories(coreDir);
            ClientInstaller.removeOldCoreJars(modsDir);
            ClientInstaller.removeOldCoreJars(coreDir);

            Path coreDest = coreDir.resolve("NoctoFabric-core.jar");
            InstallerMeta.extractBundledJar("/bundled/nocto-core.jar", coreDest);
            log.accept("[Server] Установлено ядро (вне mods/): core/" + coreDest.getFileName());
            ClientInstaller.installBundledNoctoApi(modsDir, defs, "Server", log);

            Path agentDest = coreDir.resolve("nocto-agent.jar");
            InstallerMeta.extractBundledJar("/bundled/nocto-agent.jar", agentDest);
            log.accept("[Server] Установлен JVM-агент: core/" + agentDest.getFileName());

            Path bootstrapDest = coreDir.resolve("nocto-bootstrap.jar");
            InstallerMeta.extractBundledJar("/bundled/nocto-bootstrap.jar", bootstrapDest);
            log.accept("[Server] Установлен бутстраппер: core/" + bootstrapDest.getFileName());
        }

        if (installFabricApi) {
            ClientInstaller.installFabricApiJar(modsDir, mcVersion, defs.fabricApiVersion(), log);
        }

        if (generateStartScripts) {
            writeStartBat(serverDir);
            writeStartSh(serverDir);
            log.accept("[Server] Созданы скрипты запуска: start-server.bat и start-server.sh");
        }

        log.accept("[Server] Установка сервера завершена! Папка mods/ чиста — запускай start-server.bat (Windows) или ./start-server.sh (Linux).");
    }

    private static void writeStartBat(Path serverDir) throws IOException {
        String bat = """
                @echo off
                setlocal
                cd /d "%~dp0"

                set "JAVA_EXE=java"
                for /d %%D in ("%USERPROFILE%\\.jdks\\*25*" "C:\\Program Files\\Eclipse Adoptium\\*25*" "C:\\Program Files\\Java\\*25*") do (
                    if exist "%%~fD\\bin\\java.exe" set "JAVA_EXE=%%~fD\\bin\\java.exe"
                )

                echo Starting NoctoFabric Server...
                "%JAVA_EXE%" -Xms4G -Xmx4G --enable-native-access=ALL-UNNAMED -javaagent:core/nocto-agent.jar -Dfabric.addMods=core/NoctoFabric-core.jar -jar fabric-server-launch.jar nogui
                pause
                """;
        Files.writeString(serverDir.resolve("start-server.bat"), bat.replace("\n", "\r\n"), StandardCharsets.UTF_8);
    }

    private static void writeStartSh(Path serverDir) throws IOException {
        String sh = """
                #!/usr/bin/env bash
                set -euo pipefail
                cd "$(dirname "$0")"
                exec java -Xms4G -Xmx4G --enable-native-access=ALL-UNNAMED -javaagent:core/nocto-agent.jar -Dfabric.addMods=core/NoctoFabric-core.jar -jar fabric-server-launch.jar nogui
                """;
        Path shPath = serverDir.resolve("start-server.sh");
        Files.writeString(shPath, sh, StandardCharsets.UTF_8);
    }
}
