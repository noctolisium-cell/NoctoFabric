package com.noctolisium.noctoloader;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.FieldVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Автономный движок AccessWidener (v1/v2) на базе ASM 9.8 для необфусцированного Minecraft 26.4.1.
 * Не требует fabric-loader или сторонних библиотек access-widener.
 */
public final class NoctoAccessWidenerEngine {
    private static final int ACCESSIBLE = 1;
    private static final int EXTENDABLE = 2;
    private static final int MUTABLE = 4;

    private final Map<String, Integer> classFlags = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Integer>> fieldFlags = new ConcurrentHashMap<>();
    private final Map<String, Map<String, Integer>> methodFlags = new ConcurrentHashMap<>();
    private final Set<String> affectedClasses = ConcurrentHashMap.newKeySet();

    public void read(InputStream in) throws IOException {
        try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                int comment = line.indexOf('#');
                if (comment >= 0) line = line.substring(0, comment);
                line = line.trim();
                if (line.isEmpty() || line.startsWith("accessWidener")) continue;

                String[] parts = line.split("\\s+");
                if (parts.length < 3) continue;

                int flag = switch (parts[0]) {
                    case "accessible" -> ACCESSIBLE;
                    case "extendable" -> EXTENDABLE;
                    case "mutable" -> MUTABLE;
                    default -> 0;
                };
                if (flag == 0) continue;

                String targetType = parts[1];
                String owner = parts[2].replace('.', '/');

                switch (targetType) {
                    case "class" -> {
                        classFlags.merge(owner, flag, (a, b) -> a | b);
                        affectedClasses.add(owner);
                    }
                    case "field" -> {
                        if (parts.length >= 5) {
                            String key = parts[3] + ":" + parts[4];
                            fieldFlags.computeIfAbsent(owner, k -> new ConcurrentHashMap<>())
                                    .merge(key, flag, (a, b) -> a | b);
                            affectedClasses.add(owner);
                        }
                    }
                    case "method" -> {
                        if (parts.length >= 5) {
                            String key = parts[3] + parts[4];
                            methodFlags.computeIfAbsent(owner, k -> new ConcurrentHashMap<>())
                                    .merge(key, flag, (a, b) -> a | b);
                            affectedClasses.add(owner);
                        }
                    }
                    default -> {}
                }
            }
        }
    }

    public boolean affects(String internalName) {
        return affectedClasses.contains(internalName);
    }

    public byte[] transform(String internalName, byte[] classBytes) {
        if (!affects(internalName)) {
            return classBytes;
        }
        ClassReader reader = new ClassReader(classBytes);
        ClassWriter writer = new ClassWriter(0);
        int cFlags = classFlags.getOrDefault(internalName, 0);
        Map<String, Integer> fMap = fieldFlags.get(internalName);
        Map<String, Integer> mMap = methodFlags.get(internalName);

        ClassVisitor visitor = new ClassVisitor(Opcodes.ASM9, writer) {
            @Override
            public void visit(int version, int access, String name, String signature, String superName, String[] interfaces) {
                int next = access;
                if ((cFlags & ACCESSIBLE) != 0) {
                    next = makePublic(next);
                }
                if ((cFlags & EXTENDABLE) != 0) {
                    next = makePublic(next) & ~Opcodes.ACC_FINAL;
                }
                super.visit(version, next, name, signature, superName, interfaces);
            }

            @Override
            public FieldVisitor visitField(int access, String name, String descriptor, String signature, Object value) {
                int next = access;
                if (fMap != null) {
                    int flags = fMap.getOrDefault(name + ":" + descriptor, 0);
                    if ((flags & ACCESSIBLE) != 0) next = makePublic(next);
                    if ((flags & MUTABLE) != 0) next &= ~Opcodes.ACC_FINAL;
                }
                return super.visitField(next, name, descriptor, signature, value);
            }

            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
                int next = access;
                if (mMap != null) {
                    int flags = mMap.getOrDefault(name + descriptor, 0);
                    if ((flags & ACCESSIBLE) != 0) next = makePublic(next);
                    if ((flags & EXTENDABLE) != 0) next = makePublic(next) & ~Opcodes.ACC_FINAL;
                }
                return super.visitMethod(next, name, descriptor, signature, exceptions);
            }
        };

        reader.accept(visitor, 0);
        return writer.toByteArray();
    }

    private static int makePublic(int access) {
        return (access & ~(Opcodes.ACC_PRIVATE | Opcodes.ACC_PROTECTED)) | Opcodes.ACC_PUBLIC;
    }
}
