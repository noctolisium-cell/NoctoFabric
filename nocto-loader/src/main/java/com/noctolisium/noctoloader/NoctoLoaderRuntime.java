package com.noctolisium.noctoloader;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;

/**
 * Центральный рантайм собственного загрузчика NoctoLoader (0% зависимости от Fabric Loader).
 * Отвечает за:
 * - поиск модов NoctoFabricMod.json в mods/ и nocto-mods/;
 * - загрузку внешних плагинов совместимости через SPI {@link NoctoLoaderPlugin} (например, nocto-fabric-compat);
 * - чтение AccessWidener'ов и подключение Mixin-конфигов;
 * - запуск точек входа preLaunch / main / client / server.
 */
public final class NoctoLoaderRuntime {
    public static final Logger LOGGER = LoggerFactory.getLogger("NoctoLoader");
    private static final List<String> MANIFEST_NAMES = List.of(
            "NoctoFabricMod.json",
            "noctofabricmod.json",
            "noctofabric.mod.json"
    );

    private static volatile NoctoLoaderRuntime instance;

    private final NoctoEnvironment environment;
    private final Path gameDir;
    private final Path configDir;
    private final NoctoAccessWidenerEngine accessWidener = new NoctoAccessWidenerEngine();
    private final Map<String, NoctoDiscoveredMod> mods = new LinkedHashMap<>();
    private final List<NoctoLoaderPlugin> plugins = new ArrayList<>();
    private NoctoClassLoader classLoader;

    private NoctoLoaderRuntime(NoctoEnvironment environment, Path gameDir) {
        this.environment = environment;
        this.gameDir = gameDir.toAbsolutePath().normalize();
        this.configDir = this.gameDir.resolve("config");
    }

    public static synchronized NoctoLoaderRuntime bootstrap(NoctoEnvironment environment, Path gameDir) {
        if (instance == null) {
            instance = new NoctoLoaderRuntime(environment, gameDir);
        }
        return instance;
    }

    public static NoctoLoaderRuntime getInstance() {
        NoctoLoaderRuntime current = instance;
        if (current == null) {
            current = bootstrap(NoctoEnvironment.CLIENT, Path.of("."));
        }
        return current;
    }

    public NoctoEnvironment environment() {
        return environment;
    }

    public Path gameDir() {
        return gameDir;
    }

    public Path configDir() {
        return configDir;
    }

    public NoctoClassLoader classLoader() {
        return classLoader;
    }

    public NoctoAccessWidenerEngine accessWidener() {
        return accessWidener;
    }

    public Collection<NoctoDiscoveredMod> allMods() {
        return Collections.unmodifiableCollection(mods.values());
    }

    public Optional<NoctoDiscoveredMod> getMod(String id) {
        return Optional.ofNullable(mods.get(id));
    }

    public boolean isModLoaded(String id) {
        return id != null && mods.containsKey(id);
    }

    public List<NoctoLoaderPlugin> plugins() {
        return Collections.unmodifiableList(plugins);
    }

    /**
     * Полный цикл инициализации загрузчика: сканирование JAR, плагины совместимости, AccessWidener, Mixin.
     */
    public void initialize(URL[] baseGameUrls) throws Exception {
        Files.createDirectories(configDir);
        List<Path> jarPaths = collectModJars();

        List<URL> allUrls = new ArrayList<>();
        if (baseGameUrls != null) {
            Collections.addAll(allUrls, baseGameUrls);
        }
        for (Path jar : jarPaths) {
            allUrls.add(jar.toUri().toURL());
        }

        this.classLoader = new NoctoClassLoader(
                allUrls.toArray(URL[]::new),
                NoctoLoaderRuntime.class.getClassLoader(),
                this.accessWidener
        );
        Thread.currentThread().setContextClassLoader(this.classLoader);

        // 1. Загружаем SPI-плагины совместимости (например, nocto-fabric-compat.jar из mods/)
        ServiceLoader<NoctoLoaderPlugin> serviceLoader = ServiceLoader.load(NoctoLoaderPlugin.class, this.classLoader);
        for (NoctoLoaderPlugin plugin : serviceLoader) {
            plugins.add(plugin);
            LOGGER.info("[NoctoLoader] Подключён плагин совместимости: {}", plugin.pluginId());
        }

        // 2. Сканируем родные NoctoFabricMod.json и передаём остальные JAR плагинам
        for (Path jar : jarPaths) {
            NoctoDiscoveredMod nativeMod = tryReadNoctoManifest(jar);
            if (nativeMod != null) {
                mods.put(nativeMod.id(), nativeMod);
                loadAccessWidenerFromJar(jar, nativeMod.accessWidener());
            } else {
                for (NoctoLoaderPlugin plugin : plugins) {
                    try {
                        List<NoctoDiscoveredMod> foreign = plugin.discoverMods(jar, environment);
                        if (foreign != null) {
                            for (NoctoDiscoveredMod mod : foreign) {
                                mods.putIfAbsent(mod.id(), mod);
                                loadAccessWidenerFromJar(jar, mod.accessWidener());
                            }
                        }
                    } catch (Throwable t) {
                        LOGGER.error("[NoctoLoader] Плагин {} не смог прочитать {}: {}", plugin.pluginId(), jar.getFileName(), t.getMessage(), t);
                    }
                }
            }
        }

        // 3. Регистрируем Mixin-конфиги (если SpongePowered Mixin доступен на classpath)
        tryBootstrapMixins();

        // 4. Уведомляем плагины совместимости о завершении сканирования
        for (NoctoLoaderPlugin plugin : plugins) {
            try {
                plugin.onModsLoaded(this);
            } catch (Throwable t) {
                LOGGER.error("[NoctoLoader] Ошибка onModsLoaded в плагине {}: {}", plugin.pluginId(), t.getMessage(), t);
            }
        }

        LOGGER.info("[NoctoLoader] Готово: загружено {} модов (среда: {}, плагинов совместимости: {}).",
                mods.size(), environment, plugins.size());
    }

    public void invokeEntrypoints(String phase) {
        // Родные NoctoFabricMod.json entrypoints
        for (NoctoDiscoveredMod mod : mods.values()) {
            if (!"nocto".equalsIgnoreCase(mod.format())) continue;
            List<String> classes = mod.entrypoints().getOrDefault(phase, List.of());
            for (String className : classes) {
                invokeNoctoEntrypoint(mod.id(), phase, className);
            }
        }
        // Сторонние entrypoints через плагины совместимости (например, fabric.mod.json)
        for (NoctoLoaderPlugin plugin : plugins) {
            try {
                plugin.invokeForeignEntrypoints(this, phase, this.classLoader);
            } catch (Throwable t) {
                LOGGER.error("[NoctoLoader] Ошибка запуска фазы {} в плагине {}: {}", phase, plugin.pluginId(), t.getMessage(), t);
            }
        }
    }

    private void invokeNoctoEntrypoint(String modId, String phase, String className) {
        try {
            Class<?> cls = Class.forName(className, true, this.classLoader);
            Object instanceObj = cls.getDeclaredConstructor().newInstance();
            String methodName = switch (phase) {
                case "client" -> "onInitializeClient";
                case "server" -> "onInitializeServer";
                case "preLaunch" -> "onPreLaunch";
                default -> "onInitialize";
            };
            for (Method m : cls.getMethods()) {
                if (m.getName().equals(methodName) && m.getParameterCount() == 0) {
                    m.invoke(instanceObj);
                    return;
                }
            }
        } catch (Throwable t) {
            LOGGER.error("[NoctoLoader] Ошибка entrypoint {} ({}) мода {}: {}", className, phase, modId, t.getMessage(), t);
        }
    }

    private void tryBootstrapMixins() {
        List<String> allConfigs = new ArrayList<>();
        for (NoctoDiscoveredMod mod : mods.values()) {
            allConfigs.addAll(mod.mixinConfigs());
        }
        if (allConfigs.isEmpty()) return;

        try {
            Class<?> bootstrapCls = Class.forName("org.spongepowered.asm.launch.MixinBootstrap", true, this.classLoader);
            bootstrapCls.getMethod("init").invoke(null);
            Class<?> mixinsCls = Class.forName("org.spongepowered.asm.mixin.Mixins", true, this.classLoader);
            Method addConfiguration = mixinsCls.getMethod("addConfiguration", String.class);
            for (String cfg : allConfigs) {
                addConfiguration.invoke(null, cfg);
            }
            LOGGER.info("[NoctoLoader] Зарегистрировано {} Mixin-конфигураций.", allConfigs.size());
        } catch (ClassNotFoundException ignored) {
            LOGGER.info("[NoctoLoader] SpongePowered Mixin не найден на classpath — запуск без Mixin-трансформации.");
        } catch (Throwable t) {
            LOGGER.warn("[NoctoLoader] Не удалось инициализировать Mixin: {}", t.getMessage());
        }
    }

    private void loadAccessWidenerFromJar(Path jarPath, String awPath) {
        if (awPath == null || awPath.isBlank()) return;
        try (JarFile jf = new JarFile(jarPath.toFile())) {
            JarEntry entry = jf.getJarEntry(awPath);
            if (entry != null) {
                try (InputStream in = jf.getInputStream(entry)) {
                    accessWidener.read(in);
                }
            }
        } catch (Throwable t) {
            LOGGER.warn("[NoctoLoader] Не удалось прочитать AccessWidener {} из {}: {}", awPath, jarPath.getFileName(), t.getMessage());
        }
    }

    private List<Path> collectModJars() {
        List<Path> result = new ArrayList<>();
        for (Path dir : List.of(gameDir.resolve("mods"), gameDir.resolve("nocto-mods"))) {
            if (!Files.isDirectory(dir)) continue;
            try (Stream<Path> stream = Files.list(dir)) {
                stream.filter(p -> Files.isRegularFile(p) && p.getFileName().toString().toLowerCase().endsWith(".jar"))
                        .sorted()
                        .forEach(result::add);
            } catch (Throwable t) {
                LOGGER.warn("[NoctoLoader] Ошибка чтения папки {}: {}", dir, t.getMessage());
            }
        }
        return result;
    }

    private NoctoDiscoveredMod tryReadNoctoManifest(Path jarPath) {
        try (JarFile jf = new JarFile(jarPath.toFile())) {
            JarEntry manifestEntry = null;
            for (String name : MANIFEST_NAMES) {
                manifestEntry = jf.getJarEntry(name);
                if (manifestEntry != null) break;
            }
            if (manifestEntry == null) return null;

            try (InputStreamReader reader = new InputStreamReader(jf.getInputStream(manifestEntry), StandardCharsets.UTF_8)) {
                JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
                String id = str(obj, "id", jarPath.getFileName().toString().replace(".jar", ""));
                String version = str(obj, "version", "0.0.0");
                String name = str(obj, "name", id);
                String description = str(obj, "description", "");
                String license = str(obj, "license", "MIT");
                String aw = str(obj, "accessWidener", "");

                List<String> authors = readStringList(obj.get("authors"));
                List<String> mixins = readStringList(obj.get("mixins"));
                Map<String, List<String>> entrypoints = readEntrypoints(obj.getAsJsonObject("entrypoints"));
                Map<String, String> depends = readStringMap(obj.getAsJsonObject("depends"));

                return new NoctoDiscoveredMod(
                        id, version, name, description, "nocto", license,
                        authors, jarPath, mixins, aw, entrypoints, depends
                );
            }
        } catch (Throwable t) {
            LOGGER.warn("[NoctoLoader] Ошибка разбора NoctoFabricMod.json в {}: {}", jarPath.getFileName(), t.getMessage());
            return null;
        }
    }

    private static String str(JsonObject obj, String key, String def) {
        if (obj == null || !obj.has(key) || obj.get(key).isJsonNull()) return def;
        return obj.get(key).getAsString();
    }

    private static List<String> readStringList(JsonElement el) {
        if (el == null || !el.isJsonArray()) return List.of();
        List<String> list = new ArrayList<>();
        for (JsonElement item : el.getAsJsonArray()) {
            if (item.isJsonPrimitive()) list.add(item.getAsString());
        }
        return list;
    }

    private static Map<String, List<String>> readEntrypoints(JsonObject obj) {
        if (obj == null) return Map.of();
        Map<String, List<String>> map = new LinkedHashMap<>();
        for (String key : obj.keySet()) {
            JsonElement el = obj.get(key);
            if (el != null && el.isJsonArray()) {
                JsonArray arr = el.getAsJsonArray();
                List<String> vals = new ArrayList<>();
                for (JsonElement item : arr) {
                    if (item.isJsonPrimitive()) vals.add(item.getAsString());
                }
                map.put(key, vals);
            }
        }
        return map;
    }

    private static Map<String, String> readStringMap(JsonObject obj) {
        if (obj == null) return Map.of();
        Map<String, String> map = new LinkedHashMap<>();
        for (String key : obj.keySet()) {
            JsonElement el = obj.get(key);
            if (el != null && el.isJsonPrimitive()) map.put(key, el.getAsString());
        }
        return map;
    }
}
