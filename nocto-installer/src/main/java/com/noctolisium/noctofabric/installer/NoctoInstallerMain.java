package com.noctolisium.noctofabric.installer;

import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Точка входа установщика NoctoFabric.
 * Без аргументов запускает GUI; с аргументами работает в CLI-режиме:
 *   mrpack   [--out <file.mrpack>] [--mc 26.4.1] [--loader 0.20.1] [--no-api]
 *   modrinth --profile <name> [--profiles-dir <dir>] [--mc 26.4.1] [--no-api]
 *   client   [--dir <.minecraft>] [--mc 26.4.1] [--loader 0.20.1] [--no-profile] [--no-api]
 *   server   [--dir <serverDir>] [--mc 26.4.1] [--loader 0.20.1] [--no-launcher] [--no-api] [--no-scripts]
 */
public final class NoctoInstallerMain {
    private NoctoInstallerMain() {}

    public static void main(String[] args) throws Exception {
        if (args.length == 0) {
            if (GraphicsEnvironment.isHeadless()) {
                printUsage();
                return;
            }
            SwingUtilities.invokeLater(() -> new NoctoInstallerFrame().setVisible(true));
            return;
        }

        String mode = args[0].toLowerCase();
        if (mode.equals("-h") || mode.equals("--help") || mode.equals("help")) {
            printUsage();
            return;
        }

        Map<String, String> opts = parseOptions(args, 1);
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        String mc = opts.getOrDefault("mc", defs.minecraftVersion());
        String loader = opts.getOrDefault("loader", defs.fabricLoaderVersion());
        boolean includeApi = !opts.containsKey("no-api");

        switch (mode) {
            case "mrpack" -> {
                Path out = Path.of(opts.getOrDefault("out",
                        "NoctoFabric-" + defs.coreVersion() + "-mc" + mc + ".mrpack"));
                ModrinthInstaller.exportMrpack(out, mc, loader, includeApi, System.out::println);
            }
            case "modrinth" -> {
                String profileName = opts.get("profile");
                if (profileName == null || profileName.isBlank()) {
                    System.err.println("Укажи имя профиля: modrinth --profile <ProfileName>");
                    System.exit(1);
                }
                Path profilesDir = opts.containsKey("profiles-dir")
                        ? Path.of(opts.get("profiles-dir"))
                        : InstallerMeta.defaultModrinthProfilesDir();
                ModrinthInstaller.installIntoProfile(profilesDir.resolve(profileName), mc, includeApi, System.out::println);
            }
            case "client" -> {
                Path dir = opts.containsKey("dir")
                        ? Path.of(opts.get("dir"))
                        : InstallerMeta.defaultMinecraftDir();
                boolean createProfile = !opts.containsKey("no-profile");
                ClientInstaller.install(dir, mc, loader, createProfile, true, includeApi, System.out::println);
            }
            case "server" -> {
                Path dir = Path.of(opts.getOrDefault("dir", "nocto-server"));
                boolean dlLauncher = !opts.containsKey("no-launcher");
                boolean scripts = !opts.containsKey("no-scripts");
                ServerInstaller.install(dir, mc, loader, dlLauncher, true, includeApi, scripts, System.out::println);
            }
            default -> {
                System.err.println("Неизвестный режим: " + mode);
                printUsage();
                System.exit(1);
            }
        }
    }

    private static Map<String, String> parseOptions(String[] args, int start) {
        Map<String, String> map = new HashMap<>();
        for (int i = start; i < args.length; i++) {
            String token = args[i];
            if (token.startsWith("--")) {
                String key = token.substring(2).toLowerCase();
                if (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                    map.put(key, args[++i]);
                } else {
                    map.put(key, "true");
                }
            }
        }
        return map;
    }

    private static void printUsage() {
        InstallerMeta.BundledDefaults defs = InstallerMeta.defaults();
        System.out.println("NoctoFabric Installer " + defs.coreVersion() + " (MC " + defs.minecraftVersion() + ")");
        System.out.println("Запуск без аргументов открывает графический интерфейс.");
        System.out.println();
        System.out.println("CLI-режимы:");
        System.out.println("  mrpack   [--out <file.mrpack>] [--mc 26.4.1] [--loader 0.20.1] [--no-api]");
        System.out.println("  modrinth --profile <Name> [--profiles-dir <dir>] [--mc 26.4.1] [--no-api]");
        System.out.println("  client   [--dir <.minecraft>] [--mc 26.4.1] [--loader 0.20.1] [--no-profile] [--no-api]");
        System.out.println("  server   [--dir <serverDir>] [--mc 26.4.1] [--loader 0.20.1] [--no-launcher] [--no-api] [--no-scripts]");
    }
}
