package com.noctolisium.noctofabric.installer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/**
 * Работа с метаданными установщика NoctoFabric:
 * - встроенные версии по умолчанию (nocto-installer.properties);
 * - запросы к Fabric Meta API (версии Minecraft, Fabric Loader, профили, серверный лаунчер);
 * - поиск актуального Fabric API на Modrinth API;
 * - извлечение встроенных JAR из bundled/ и скачивание файлов.
 */
public final class InstallerMeta {
    private static final String FABRIC_META_BASE = "https://meta.fabricmc.net";
    private static final String FABRIC_MAVEN_BASE = "https://maven.fabricmc.net";
    private static final String MODRINTH_API_BASE = "https://api.modrinth.com";
    private static final String FABRIC_API_MODRINTH_ID = "P7dR8mSH";

    private static String userAgent() {
        return "NoctoFabric-Installer/" + defaults().coreVersion();
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(12))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();

    private static volatile BundledDefaults cachedDefaults;

    private InstallerMeta() {}

    public record BundledDefaults(
            String coreVersion,
            String minecraftVersion,
            String fabricLoaderVersion,
            String fabricApiVersion,
            String noctoApiVersion
    ) {}

    public record ModrinthFileInfo(
            String filename,
            String downloadUrl,
            String sha1,
            String sha512,
            long fileSize
    ) {}

    public static BundledDefaults defaults() {
        BundledDefaults current = cachedDefaults;
        if (current != null) {
            return current;
        }
        Properties props = new Properties();
        try (InputStream in = InstallerMeta.class.getResourceAsStream("/nocto-installer.properties")) {
            if (in != null) {
                props.load(in);
            }
        } catch (IOException ignored) {
        }
        BundledDefaults loaded = new BundledDefaults(
                props.getProperty("core_version", "unknown"),
                props.getProperty("minecraft_version", "26.4.1"),
                props.getProperty("fabric_loader_version", "0.20.1"),
                props.getProperty("fabric_api_version", "0.170.0+26.4.1"),
                props.getProperty("nocto_api_version", "unknown")
        );
        cachedDefaults = loaded;
        return loaded;
    }

    public static List<String> fetchMinecraftVersions(boolean includeSnapshots) throws IOException, InterruptedException {
        String body = httpGetString(FABRIC_META_BASE + "/v2/versions/game");
        List<Object> arr = MinimalJson.parseArray(body);
        List<String> out = new ArrayList<>();
        for (Object item : arr) {
            if (item instanceof Map<?, ?> m) {
                Object verObj = m.get("version");
                Object stableObj = m.get("stable");
                boolean stable = Boolean.TRUE.equals(stableObj);
                if (verObj != null && (includeSnapshots || stable)) {
                    out.add(String.valueOf(verObj));
                }
            }
        }
        return out;
    }

    public static List<String> fetchLoaderVersions() throws IOException, InterruptedException {
        String body = httpGetString(FABRIC_META_BASE + "/v2/versions/loader");
        List<Object> arr = MinimalJson.parseArray(body);
        List<String> out = new ArrayList<>();
        for (Object item : arr) {
            if (item instanceof Map<?, ?> m) {
                Object verObj = m.get("version");
                if (verObj != null) {
                    out.add(String.valueOf(verObj));
                }
            }
        }
        return out;
    }

    public static String fetchFabricProfileJson(String mcVersion, String loaderVersion) throws IOException, InterruptedException {
        String url = FABRIC_META_BASE + "/v2/versions/loader/"
                + urlEncode(mcVersion) + "/"
                + urlEncode(loaderVersion) + "/profile/json";
        return httpGetString(url);
    }

    public static String fabricServerLauncherUrl(String mcVersion, String loaderVersion) {
        String installerVer = resolveLatestFabricInstallerVersion();
        return FABRIC_META_BASE + "/v2/versions/loader/"
                + urlEncode(mcVersion) + "/"
                + urlEncode(loaderVersion) + "/"
                + urlEncode(installerVer) + "/server/jar";
    }

    private static String resolveLatestFabricInstallerVersion() {
        try {
            String body = httpGetString(FABRIC_META_BASE + "/v2/versions/installer");
            List<Object> arr = MinimalJson.parseArray(body);
            for (Object item : arr) {
                if (item instanceof Map<?, ?> m && m.get("version") != null) {
                    return String.valueOf(m.get("version"));
                }
            }
        } catch (Exception ignored) {
        }
        return "1.0.3";
    }

    public static String fabricApiMavenUrl(String fabricApiVersion) {
        String enc = urlEncode(fabricApiVersion);
        return FABRIC_MAVEN_BASE + "/net/fabricmc/fabric-api/fabric-api/" + enc + "/fabric-api-" + enc + ".jar";
    }

    @SuppressWarnings("unchecked")
    public static ModrinthFileInfo resolveFabricApiOnModrinth(String mcVersion) {
        try {
            String gameVersions = urlEncode("[\"" + mcVersion + "\"]");
            String loaders = urlEncode("[\"fabric\"]");
            String url = MODRINTH_API_BASE + "/v2/project/" + FABRIC_API_MODRINTH_ID
                    + "/version?game_versions=" + gameVersions + "&loaders=" + loaders;
            String body = httpGetString(url);
            List<Object> versions = MinimalJson.parseArray(body);
            if (versions.isEmpty()) {
                return null;
            }
            Object first = versions.get(0);
            if (!(first instanceof Map<?, ?> verMap)) {
                return null;
            }
            Object filesObj = verMap.get("files");
            if (!(filesObj instanceof List<?> filesList) || filesList.isEmpty()) {
                return null;
            }
            Map<String, Object> chosen = null;
            for (Object fObj : filesList) {
                if (fObj instanceof Map<?, ?> fm) {
                    if (chosen == null || Boolean.TRUE.equals(fm.get("primary"))) {
                        chosen = (Map<String, Object>) fm;
                        if (Boolean.TRUE.equals(fm.get("primary"))) {
                            break;
                        }
                    }
                }
            }
            if (chosen == null) {
                return null;
            }
            String filename = stringOrEmpty(chosen.get("filename"));
            String dlUrl = stringOrEmpty(chosen.get("url"));
            long size = chosen.get("size") instanceof Number n ? n.longValue() : 0L;
            String sha1 = "";
            String sha512 = "";
            if (chosen.get("hashes") instanceof Map<?, ?> hashes) {
                sha1 = stringOrEmpty(hashes.get("sha1"));
                sha512 = stringOrEmpty(hashes.get("sha512"));
            }
            if (filename.isEmpty() || dlUrl.isEmpty()) {
                return null;
            }
            return new ModrinthFileInfo(filename, dlUrl, sha1, sha512, size);
        } catch (Exception ignored) {
            return null;
        }
    }

    public static boolean hasBundledResource(String resourcePath) {
        return InstallerMeta.class.getResource(resourcePath) != null;
    }

    public static void extractBundledJar(String resourcePath, Path dest) throws IOException {
        if (dest.getParent() != null) {
            Files.createDirectories(dest.getParent());
        }
        try (InputStream in = InstallerMeta.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IOException("Встроенный ресурс не найден в JAR установщика: " + resourcePath);
            }
            Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static boolean extractBundledIfPresent(String resourcePath, Path dest) throws IOException {
        try (InputStream in = InstallerMeta.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return false;
            }
            if (dest.getParent() != null) {
                Files.createDirectories(dest.getParent());
            }
            Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
            return true;
        }
    }

    public static byte[] readBundledBytes(String resourcePath) throws IOException {
        try (InputStream in = InstallerMeta.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IOException("Встроенный ресурс не найден в JAR установщика: " + resourcePath);
            }
            return in.readAllBytes();
        }
    }

    public static byte[] readBundledBytesIfPresent(String resourcePath) throws IOException {
        try (InputStream in = InstallerMeta.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }

    public static void downloadFile(String url, Path dest) throws IOException, InterruptedException {
        if (dest.getParent() != null) {
            Files.createDirectories(dest.getParent());
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", userAgent())
                .timeout(Duration.ofSeconds(60))
                .GET()
                .build();
        HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode() + " при скачивании " + url);
        }
        Path tmp = dest.resolveSibling(dest.getFileName().toString() + ".part");
        try (InputStream in = resp.body()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
    }

    public static Path defaultMinecraftDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData, ".minecraft");
            }
            return Path.of(home, "AppData", "Roaming", ".minecraft");
        }
        if (os.contains("mac")) {
            return Path.of(home, "Library", "Application Support", "minecraft");
        }
        return Path.of(home, ".minecraft");
    }

    public static Path defaultModrinthProfilesDir() {
        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String appData = System.getenv("APPDATA");
            if (appData != null && !appData.isBlank()) {
                return Path.of(appData, "ModrinthApp", "profiles");
            }
            return Path.of(home, "AppData", "Roaming", "ModrinthApp", "profiles");
        }
        if (os.contains("mac")) {
            return Path.of(home, "Library", "Application Support", "ModrinthApp", "profiles");
        }
        return Path.of(home, ".config", "ModrinthApp", "profiles");
    }

    private static String httpGetString(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("User-Agent", userAgent())
                .header("Accept", "application/json")
                .timeout(Duration.ofSeconds(20))
                .GET()
                .build();
        HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IOException("HTTP " + resp.statusCode() + " от " + url);
        }
        return resp.body();
    }

    private static String urlEncode(String raw) {
        return URLEncoder.encode(raw, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String stringOrEmpty(Object obj) {
        return obj == null ? "" : String.valueOf(obj);
    }
}
