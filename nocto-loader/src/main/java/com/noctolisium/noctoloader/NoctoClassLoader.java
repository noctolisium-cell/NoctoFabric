package com.noctolisium.noctoloader;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Собственный загрузчик классов NoctoLoader (parent-last для классов игры и модов).
 * Прогоняет байткод через NoctoAccessWidenerEngine и (если подключён) Mixin-трансформер до defineClass.
 */
public final class NoctoClassLoader extends URLClassLoader {
    private static final List<String> PARENT_ONLY_PREFIXES = List.of(
            "java.",
            "javax.",
            "jdk.",
            "sun.",
            "com.sun.",
            "org.w3c.",
            "org.xml.",
            "org.ietf.",
            "org.objectweb.asm.",
            "org.spongepowered.",
            "org.slf4j.",
            "org.apache.logging.",
            "com.google.gson.",
            "com.noctolisium.noctoloader."
    );

    private final NoctoAccessWidenerEngine accessWidener;
    private volatile BiFunction<String, byte[], byte[]> extraBytecodeTransformer;

    static {
        registerAsParallelCapable();
    }

    public NoctoClassLoader(URL[] urls, ClassLoader parent, NoctoAccessWidenerEngine accessWidener) {
        super("NoctoClassLoader", urls, parent);
        this.accessWidener = accessWidener;
    }

    public void addModUrl(URL url) {
        if (url != null) {
            super.addURL(url);
        }
    }

    public void setExtraBytecodeTransformer(BiFunction<String, byte[], byte[]> transformer) {
        this.extraBytecodeTransformer = transformer;
    }

    @Override
    protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
        synchronized (getClassLoadingLock(name)) {
            Class<?> loaded = findLoadedClass(name);
            if (loaded != null) {
                if (resolve) resolveClass(loaded);
                return loaded;
            }

            if (isParentOnly(name)) {
                return super.loadClass(name, resolve);
            }

            try {
                Class<?> found = findClass(name);
                if (resolve) resolveClass(found);
                return found;
            } catch (ClassNotFoundException ignored) {
                return super.loadClass(name, resolve);
            }
        }
    }

    @Override
    protected Class<?> findClass(String name) throws ClassNotFoundException {
        String internalName = name.replace('.', '/');
        String resourcePath = internalName + ".class";
        URL resource = findResource(resourcePath);
        if (resource == null) {
            throw new ClassNotFoundException(name);
        }

        byte[] bytes;
        try (InputStream in = resource.openStream()) {
            bytes = in.readAllBytes();
        } catch (IOException e) {
            throw new ClassNotFoundException("Failed to read class bytes for " + name, e);
        }

        if (accessWidener != null && accessWidener.affects(internalName)) {
            bytes = accessWidener.transform(internalName, bytes);
        }

        BiFunction<String, byte[], byte[]> transformer = this.extraBytecodeTransformer;
        if (transformer != null) {
            bytes = transformer.apply(name, bytes);
        }

        int lastDot = name.lastIndexOf('.');
        if (lastDot > 0) {
            String pkgName = name.substring(0, lastDot);
            if (getDefinedPackage(pkgName) == null) {
                try {
                    definePackage(pkgName, null, null, null, null, null, null, null);
                } catch (IllegalArgumentException ignored) {
                }
            }
        }

        return defineClass(name, bytes, 0, bytes.length);
    }

    private static boolean isParentOnly(String name) {
        for (String prefix : PARENT_ONLY_PREFIXES) {
            if (name.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }
}
