package com.noctolisium.noctofabric.agent;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

/**
 * ASM 9.8 байткод-трансформер NoctoAgent.
 * Работает без пересчёта StackMap-фреймов (ClassWriter(..., 0)), так как все подмены
 * сохраняют идентичную сигнатуру стека операндов — нулевые тормоза и 100% валидный байткод Java 25.
 */
public final class NoctoBytecodeTransformer implements ClassFileTransformer {
    private static final String HOOKS_OWNER = "com/noctolisium/noctofabric/agent/NoctoRuntimeHooks";

    private static final String[] SKIPPED_PREFIXES = {
            "java/",
            "javax/",
            "jdk/",
            "sun/",
            "com/sun/",
            "org/objectweb/asm/",
            "org/spongepowered/asm/",
            "net/fabricmc/loader/",
            "com/noctolisium/noctofabric/agent/",
            "com/noctolisium/noctofabric/bootstrap/",
            "org/sqlite/",
            "org/postgresql/",
            "com/zaxxer/hikari/"
    };

    private final boolean redirectTime;
    private final boolean redirectRandom;
    private final boolean guardDangerousExec;

    public NoctoBytecodeTransformer(boolean redirectTime, boolean redirectRandom, boolean guardDangerousExec) {
        this.redirectTime = redirectTime;
        this.redirectRandom = redirectRandom;
        this.guardDangerousExec = guardDangerousExec;
    }

    @Override
    public byte[] transform(
            Module module,
            ClassLoader loader,
            String className,
            Class<?> classBeingRedefined,
            ProtectionDomain protectionDomain,
            byte[] classfileBuffer
    ) {
        if (className == null || shouldSkip(className)) {
            return null;
        }

        try {
            ClassReader reader = new ClassReader(classfileBuffer);
            ClassWriter writer = new ClassWriter(reader, 0);
            RewriteClassVisitor visitor = new RewriteClassVisitor(writer);
            reader.accept(visitor, 0);

            if (!visitor.modified) {
                return null;
            }
            NoctoRuntimeHooks.recordTransformedClass();
            return writer.toByteArray();
        } catch (Throwable t) {
            System.err.println("[NoctoAgent] Пропуск трансформации " + className + ": " + t.getMessage());
            return null;
        }
    }

    private static boolean shouldSkip(String className) {
        for (String prefix : SKIPPED_PREFIXES) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private final class RewriteClassVisitor extends ClassVisitor {
        boolean modified = false;

        RewriteClassVisitor(ClassVisitor delegate) {
            super(Opcodes.ASM9, delegate);
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            MethodVisitor mv = super.visitMethod(access, name, descriptor, signature, exceptions);
            if (mv == null) {
                return null;
            }
            return new MethodVisitor(Opcodes.ASM9, mv) {
                @Override
                public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean isInterface) {
                    // 1. Синхронизированное время: System.currentTimeMillis() -> NoctoRuntimeHooks.currentTimeMillis()
                    if (redirectTime
                            && opcode == Opcodes.INVOKESTATIC
                            && "java/lang/System".equals(owner)
                            && "currentTimeMillis".equals(mName)
                            && "()J".equals(mDesc)) {
                        modified = true;
                        NoctoRuntimeHooks.recordTimeRedirect();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS_OWNER, "currentTimeMillis", "()J", false);
                        return;
                    }

                    // 2. Перехват Math.random() -> NoctoRuntimeHooks.randomDouble()
                    if (redirectRandom
                            && opcode == Opcodes.INVOKESTATIC
                            && "java/lang/Math".equals(owner)
                            && "random".equals(mName)
                            && "()D".equals(mDesc)) {
                        modified = true;
                        NoctoRuntimeHooks.recordRandomRedirect();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS_OWNER, "randomDouble", "()D", false);
                        return;
                    }

                    // 3. Перехват java.util.Random.nextDouble() -> NoctoRuntimeHooks.randomNextDouble(Random)
                    if (redirectRandom
                            && opcode == Opcodes.INVOKEVIRTUAL
                            && "java/util/Random".equals(owner)
                            && "nextDouble".equals(mName)
                            && "()D".equals(mDesc)) {
                        modified = true;
                        NoctoRuntimeHooks.recordRandomRedirect();
                        super.visitMethodInsn(Opcodes.INVOKESTATIC, HOOKS_OWNER, "randomNextDouble", "(Ljava/util/Random;)D", false);
                        return;
                    }

                    // 4. Защитная песочница: перехват ProcessBuilder.start() и Runtime.exec(...)
                    if (guardDangerousExec) {
                        if (opcode == Opcodes.INVOKEVIRTUAL
                                && "java/lang/ProcessBuilder".equals(owner)
                                && "start".equals(mName)
                                && "()Ljava/lang/Process;".equals(mDesc)) {
                            modified = true;
                            super.visitMethodInsn(
                                    Opcodes.INVOKESTATIC,
                                    HOOKS_OWNER,
                                    "guardedProcessStart",
                                    "(Ljava/lang/ProcessBuilder;)Ljava/lang/Process;",
                                    false
                            );
                            return;
                        }
                        if (opcode == Opcodes.INVOKEVIRTUAL
                                && "java/lang/Runtime".equals(owner)
                                && "exec".equals(mName)) {
                            if ("(Ljava/lang/String;)Ljava/lang/Process;".equals(mDesc)) {
                                modified = true;
                                super.visitMethodInsn(
                                        Opcodes.INVOKESTATIC,
                                        HOOKS_OWNER,
                                        "guardedRuntimeExec",
                                        "(Ljava/lang/Runtime;Ljava/lang/String;)Ljava/lang/Process;",
                                        false
                                );
                                return;
                            }
                            if ("([Ljava/lang/String;)Ljava/lang/Process;".equals(mDesc)) {
                                modified = true;
                                super.visitMethodInsn(
                                        Opcodes.INVOKESTATIC,
                                        HOOKS_OWNER,
                                        "guardedRuntimeExecArray",
                                        "(Ljava/lang/Runtime;[Ljava/lang/String;)Ljava/lang/Process;",
                                        false
                                );
                                return;
                            }
                        }
                    }

                    super.visitMethodInsn(opcode, owner, mName, mDesc, isInterface);
                }
            };
        }
    }
}
