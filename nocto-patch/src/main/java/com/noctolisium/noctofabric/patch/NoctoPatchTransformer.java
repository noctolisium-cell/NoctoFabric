package com.noctolisium.noctofabric.patch;

import com.noctolisium.noctofabric.patch.NoctoPatchSpec.AddFieldOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.ConstDoubleOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.ConstIntOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookPosition;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.PatchUnit;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.RedirectStaticOp;

import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.ClassTransform;
import java.lang.classfile.CodeBuilder;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeTransform;
import java.lang.classfile.MethodModel;
import java.lang.classfile.MethodTransform;
import java.lang.classfile.Opcode;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.lang.classfile.instruction.ReturnInstruction;
import java.lang.constant.ClassDesc;
import java.lang.constant.ConstantDesc;
import java.lang.constant.MethodTypeDesc;
import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Собственный байткод-трансформер NoctoPatch на базе встроенного Java 25 Class-File API (java.lang.classfile).
 * Не требует стороннего ASM, SpongePowered Mixin или refmap.
 * Поддерживает конфликтоустойчивые цепочки патчей, инъекцию полей и безопасный hot-reload через retransformClasses.
 */
public final class NoctoPatchTransformer implements ClassFileTransformer {
    private static final MethodTypeDesc VOID_NO_ARGS = MethodTypeDesc.ofDescriptor("()V");

    @Override
    public byte[] transform(
            Module module,
            ClassLoader loader,
            String className,
            Class<?> classBeingRedefined,
            ProtectionDomain protectionDomain,
            byte[] classfileBuffer
    ) {
        if (className == null || classfileBuffer == null) {
            return null;
        }
        List<PatchUnit> patches = NoctoPatchRegistry.patchesFor(className);
        if (patches.isEmpty()) {
            return null;
        }

        boolean isRetransform = classBeingRedefined != null;
        try {
            ClassFile cf = ClassFile.of();
            ClassModel model = cf.parse(classfileBuffer);
            AtomicInteger appliedOps = new AtomicInteger(0);

            Set<String> existingFields = new HashSet<>();
            for (var field : model.fields()) {
                existingFields.add(field.fieldName().stringValue());
            }

            ClassTransform methodTransform = (cb, ce) -> {
                if (ce instanceof MethodModel mm && hasMatchingMethodOp(patches, mm)) {
                    String mName = mm.methodName().stringValue();
                    String mDesc = mm.methodType().stringValue();
                    cb.transformMethod(mm, MethodTransform.transformingCode(
                            CodeTransform.ofStateful(() -> new MethodBodyPatcher(patches, mName, mDesc, appliedOps))
                    ));
                } else {
                    cb.with(ce);
                }
            };

            ClassTransform fullTransform = methodTransform;

            // Встраивание новых полей (пропускается при горячей перезагрузке, т.к. JVM HotSwap запрещает менять схему полей)
            if (!isRetransform) {
                List<AddFieldOp> fieldsToAdd = patches.stream()
                        .flatMap(p -> p.addedFields().stream())
                        .filter(f -> !existingFields.contains(f.fieldName()))
                        .toList();
                if (!fieldsToAdd.isEmpty()) {
                    fullTransform = fullTransform.andThen(ClassTransform.endHandler(cb -> {
                        Set<String> added = new HashSet<>();
                        for (AddFieldOp f : fieldsToAdd) {
                            if (added.add(f.fieldName())) {
                                cb.withField(f.fieldName(), ClassDesc.ofDescriptor(f.fieldDescriptor()), ClassFile.ACC_PUBLIC);
                                appliedOps.incrementAndGet();
                            }
                        }
                    }));
                }
            }

            byte[] out = cf.transformClass(model, fullTransform);
            if (appliedOps.get() == 0) {
                return null;
            }

            NoctoPatchRegistry.recordApplied(className, appliedOps.get());
            System.out.printf("[NoctoPatch] Применено %d опер. (%d патчей) -> %s%s%n",
                    appliedOps.get(), patches.size(), className.replace('/', '.'),
                    isRetransform ? " [HOT-RELOAD]" : "");
            return out;
        } catch (Throwable t) {
            NoctoPatchRegistry.recordFailure();
            System.err.printf("[NoctoPatch] Ошибка трансформации %s: %s%n", className, t.getMessage());
            return null;
        }
    }

    private static boolean hasMatchingMethodOp(List<PatchUnit> patches, MethodModel method) {
        String name = method.methodName().stringValue();
        String desc = method.methodType().stringValue();
        for (PatchUnit p : patches) {
            for (HookOp h : p.hooks()) {
                if (h.matchesMethod(name, desc)) return true;
            }
            for (ConstIntOp c : p.intConsts()) {
                if (c.matchesMethod(name)) return true;
            }
            for (ConstDoubleOp d : p.doubleConsts()) {
                if (d.matchesMethod(name)) return true;
            }
            for (RedirectStaticOp r : p.staticRedirects()) {
                if (r.matchesMethod(name)) return true;
            }
        }
        return false;
    }

    private static final class MethodBodyPatcher implements CodeTransform {
        private final List<PatchUnit> patches;
        private final String currentMethodName;
        private final String currentMethodDesc;
        private final AtomicInteger appliedOps;

        MethodBodyPatcher(List<PatchUnit> patches, String methodName, String methodDesc, AtomicInteger appliedOps) {
            this.patches = patches;
            this.currentMethodName = methodName;
            this.currentMethodDesc = methodDesc;
            this.appliedOps = appliedOps;
        }

        @Override
        public void atStart(CodeBuilder builder) {
            for (PatchUnit p : patches) {
                for (HookOp h : p.hooks()) {
                    if (h.position() == HookPosition.BEFORE && h.matchesMethod(currentMethodName, currentMethodDesc)) {
                        builder.invokestatic(
                                ClassDesc.ofInternalName(h.hookOwnerInternal()),
                                h.hookMethodName(),
                                VOID_NO_ARGS
                        );
                        appliedOps.incrementAndGet();
                    }
                }
            }
        }

        @Override
        public void accept(CodeBuilder builder, CodeElement element) {
            // 1. BEFORE RETURN -> AFTER hooks
            if (element instanceof ReturnInstruction) {
                for (PatchUnit p : patches) {
                    for (HookOp h : p.hooks()) {
                        if (h.position() == HookPosition.AFTER && h.matchesMethod(currentMethodName, currentMethodDesc)) {
                            builder.invokestatic(
                                    ClassDesc.ofInternalName(h.hookOwnerInternal()),
                                    h.hookMethodName(),
                                    VOID_NO_ARGS
                            );
                            appliedOps.incrementAndGet();
                        }
                    }
                }
                builder.with(element);
                return;
            }

            // 2. Replace int / double constants
            if (element instanceof ConstantInstruction ci) {
                ConstantDesc val = ci.constantValue();
                if (val instanceof Integer iv) {
                    for (PatchUnit p : patches) {
                        for (ConstIntOp op : p.intConsts()) {
                            if (op.matchesMethod(currentMethodName) && op.fromValue() == iv) {
                                builder.loadConstant(op.toValue());
                                appliedOps.incrementAndGet();
                                return;
                            }
                        }
                    }
                } else if (val instanceof Double dv) {
                    for (PatchUnit p : patches) {
                        for (ConstDoubleOp op : p.doubleConsts()) {
                            if (op.matchesMethod(currentMethodName) && Double.compare(op.fromValue(), dv) == 0) {
                                builder.loadConstant(op.toValue());
                                appliedOps.incrementAndGet();
                                return;
                            }
                        }
                    }
                }
            }

            // 3. Redirect static call
            if (element instanceof InvokeInstruction inv && inv.opcode() == Opcode.INVOKESTATIC) {
                String owner = inv.owner().asInternalName();
                String name = inv.name().stringValue();
                String desc = inv.type().stringValue();
                for (PatchUnit p : patches) {
                    for (RedirectStaticOp r : p.staticRedirects()) {
                        if (r.matchesMethod(currentMethodName)
                                && r.origOwnerInternal().equals(owner)
                                && r.origMethodName().equals(name)
                                && r.descriptor().equals(desc)) {
                            builder.invokestatic(
                                    ClassDesc.ofInternalName(r.hookOwnerInternal()),
                                    r.hookMethodName(),
                                    MethodTypeDesc.ofDescriptor(desc)
                            );
                            appliedOps.incrementAndGet();
                            return;
                        }
                    }
                }
            }

            builder.with(element);
        }
    }
}
