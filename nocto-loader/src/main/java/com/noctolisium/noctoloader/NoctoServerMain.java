package com.noctolisium.noctoloader;

import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.Path;

/**
 * Автономная серверная точка входа NoctoLoader (замена KnotServer / Fabric Loader).
 */
public final class NoctoServerMain {
    private NoctoServerMain() {}

    public static void main(String[] args) throws Throwable {
        Path gameDir = Path.of(".");
        NoctoLoaderRuntime runtime = NoctoLoaderRuntime.bootstrap(NoctoEnvironment.SERVER, gameDir);
        runtime.initialize(new URL[0]);
        runtime.invokeEntrypoints("preLaunch");

        Class<?> serverMain = Class.forName("net.minecraft.server.Main", true, runtime.classLoader());
        Method mainMethod = serverMain.getMethod("main", String[].class);
        mainMethod.invoke(null, (Object) args);
    }
}
