package com.noctolisium.noctoloader;

import java.lang.reflect.Method;
import java.net.URL;
import java.nio.file.Path;

/**
 * Автономная клиентская точка входа NoctoLoader (замена KnotClient / Fabric Loader).
 * Запускается лаунчером напрямую через mainClass: com.noctolisium.noctoloader.NoctoClientMain.
 */
public final class NoctoClientMain {
    private NoctoClientMain() {}

    public static void main(String[] args) throws Throwable {
        Path gameDir = resolveGameDir(args);
        NoctoLoaderRuntime runtime = NoctoLoaderRuntime.bootstrap(NoctoEnvironment.CLIENT, gameDir);
        runtime.initialize(new URL[0]);
        runtime.invokeEntrypoints("preLaunch");

        Class<?> mcMain = Class.forName("net.minecraft.client.main.Main", true, runtime.classLoader());
        Method mainMethod = mcMain.getMethod("main", String[].class);
        mainMethod.invoke(null, (Object) args);
    }

    private static Path resolveGameDir(String[] args) {
        if (args != null) {
            for (int i = 0; i < args.length - 1; i++) {
                if ("--gameDir".equals(args[i])) {
                    return Path.of(args[i + 1]);
                }
            }
        }
        return Path.of(".");
    }
}
