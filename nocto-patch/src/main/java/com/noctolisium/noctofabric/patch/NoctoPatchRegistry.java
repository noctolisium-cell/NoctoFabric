package com.noctolisium.noctofabric.patch;

import com.noctolisium.noctofabric.patch.NoctoPatchSpec.AddFieldOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.ConstIntOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookPosition;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.PatchUnit;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.RedirectStaticOp;
import com.noctolisium.noctofabric.patch.api.NoctoPatch;
import com.noctolisium.noctofabric.patch.api.PatchAfter;
import com.noctolisium.noctofabric.patch.api.PatchBefore;
import com.noctolisium.noctofabric.patch.api.PatchField;
import com.noctolisium.noctofabric.patch.api.PatchRedirectStatic;
import com.noctolisium.noctofabric.patch.api.PatchReplaceInt;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Центральный реестр патчей NoctoPatch с приоритетным конвейером и статистикой применения.
 */
public final class NoctoPatchRegistry {
    private static final Map<String, List<PatchUnit>> BY_TARGET = new ConcurrentHashMap<>();
    private static final Map<String, PatchUnit> BY_ID = new ConcurrentHashMap<>();
    private static final Set<String> APPLIED_TARGETS = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger TRANSFORMED_CLASSES = new AtomicInteger();
    private static final AtomicInteger APPLIED_OPS = new AtomicInteger();
    private static final AtomicInteger FAILED_TRANSFORMS = new AtomicInteger();

    private NoctoPatchRegistry() {}

    public static synchronized void register(PatchUnit unit) {
        if (unit == null || unit.targetClassInternal().isBlank()) return;
        PatchUnit prev = BY_ID.put(unit.id(), unit);
        if (prev != null) {
            removeFromTarget(prev);
        }
        BY_TARGET.compute(unit.targetClassInternal(), (k, list) -> {
            List<PatchUnit> next = list == null ? new ArrayList<>() : new ArrayList<>(list);
            next.add(unit);
            next.sort(Comparator.comparingInt(PatchUnit::priority).reversed().thenComparing(PatchUnit::id));
            return Collections.unmodifiableList(next);
        });
    }

    public static synchronized void clearBySourcePrefix(String sourcePrefix) {
        List<PatchUnit> toRemove = new ArrayList<>();
        for (PatchUnit unit : BY_ID.values()) {
            if (unit.source().startsWith(sourcePrefix)) {
                toRemove.add(unit);
            }
        }
        for (PatchUnit unit : toRemove) {
            BY_ID.remove(unit.id());
            removeFromTarget(unit);
        }
    }

    private static void removeFromTarget(PatchUnit unit) {
        BY_TARGET.computeIfPresent(unit.targetClassInternal(), (k, list) -> {
            List<PatchUnit> next = new ArrayList<>(list);
            next.removeIf(p -> p.id().equals(unit.id()));
            return next.isEmpty() ? null : Collections.unmodifiableList(next);
        });
    }

    /**
     * Регистрирует Java-класс, помеченный @NoctoPatch.
     */
    public static void registerAnnotated(Class<?> patchClass) {
        NoctoPatch meta = patchClass.getAnnotation(NoctoPatch.class);
        if (meta == null) return;

        String targetInternal = NoctoPatchSpec.toInternalName(meta.target());
        String ownerInternal = NoctoPatchSpec.toInternalName(patchClass.getName());
        String id = meta.id().isBlank() ? patchClass.getName() : meta.id();

        List<HookOp> hooks = new ArrayList<>();
        List<ConstIntOp> ints = new ArrayList<>();
        List<RedirectStaticOp> redirects = new ArrayList<>();
        List<AddFieldOp> fields = new ArrayList<>();

        for (PatchReplaceInt r : patchClass.getAnnotationsByType(PatchReplaceInt.class)) {
            ints.add(new ConstIntOp(r.method(), r.from(), r.to()));
        }
        for (PatchField f : patchClass.getAnnotationsByType(PatchField.class)) {
            fields.add(new AddFieldOp(f.name(), f.descriptor()));
        }
        for (Method m : patchClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers()) || !Modifier.isPublic(m.getModifiers())) {
                continue;
            }
            PatchBefore before = m.getAnnotation(PatchBefore.class);
            if (before != null) {
                hooks.add(new HookOp(HookPosition.BEFORE, before.method(), before.descriptor(), ownerInternal, m.getName()));
            }
            PatchAfter after = m.getAnnotation(PatchAfter.class);
            if (after != null) {
                hooks.add(new HookOp(HookPosition.AFTER, after.method(), after.descriptor(), ownerInternal, m.getName()));
            }
            PatchRedirectStatic redir = m.getAnnotation(PatchRedirectStatic.class);
            if (redir != null) {
                redirects.add(new RedirectStaticOp(
                        redir.method(),
                        NoctoPatchSpec.toInternalName(redir.owner()),
                        redir.name(),
                        redir.descriptor(),
                        ownerInternal,
                        m.getName()
                ));
            }
        }

        register(new PatchUnit(
                id,
                "java:" + patchClass.getName(),
                targetInternal,
                meta.priority(),
                meta.optional(),
                List.copyOf(hooks),
                List.copyOf(ints),
                List.of(),
                List.copyOf(redirects),
                List.copyOf(fields)
        ));
    }

    public static List<PatchUnit> patchesFor(String internalClassName) {
        return BY_TARGET.getOrDefault(internalClassName, List.of());
    }

    public static Set<String> allTargets() {
        return Collections.unmodifiableSet(BY_TARGET.keySet());
    }

    public static Map<String, PatchUnit> allPatches() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(BY_ID));
    }

    public static void recordApplied(String internalClassName, int opsCount) {
        APPLIED_TARGETS.add(internalClassName);
        TRANSFORMED_CLASSES.incrementAndGet();
        APPLIED_OPS.addAndGet(opsCount);
    }

    public static void recordFailure() {
        FAILED_TRANSFORMS.incrementAndGet();
    }

    public static int transformedClassCount() {
        return TRANSFORMED_CLASSES.get();
    }

    public static int appliedOpsCount() {
        return APPLIED_OPS.get();
    }

    public static int failedTransformCount() {
        return FAILED_TRANSFORMS.get();
    }

    public static Set<String> appliedTargets() {
        return Collections.unmodifiableSet(APPLIED_TARGETS);
    }
}
