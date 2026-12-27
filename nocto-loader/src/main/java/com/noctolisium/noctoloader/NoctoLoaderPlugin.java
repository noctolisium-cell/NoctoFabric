package com.noctolisium.noctoloader;

import java.nio.file.Path;
import java.util.List;

/**
 * Точка расширения NoctoLoader (SPI через META-INF/services/com.noctolisium.noctoloader.NoctoLoaderPlugin).
 * Позволяет внешним модулям совместимости (например, nocto-fabric-compat из NoctoFabricAPI)
 * подключать сторонние форматы модов (fabric.mod.json) без привязки самого ядра к Fabric Loader.
 */
public interface NoctoLoaderPlugin {
    /**
     * Уникальный идентификатор плагина (например, "fabric-compat").
     */
    String pluginId();

    /**
     * Вызывается при сканировании JAR-файла, если в нём не найден NoctoFabricMod.json
     * (или если плагин хочет дополнительно обработать JAR).
     */
    List<NoctoDiscoveredMod> discoverMods(Path jarPath, NoctoEnvironment environment);

    /**
     * Вызывается после формирования списка всех модов и настройки NoctoClassLoader.
     */
    default void onModsLoaded(NoctoLoaderRuntime runtime) {}

    /**
     * Вызывается на фазах инициализации ("preLaunch", "main", "client", "server")
     * для запуска сторонних точек входа (например, ModInitializer / ClientModInitializer).
     */
    default void invokeForeignEntrypoints(NoctoLoaderRuntime runtime, String phase, ClassLoader gameClassLoader) {}
}
