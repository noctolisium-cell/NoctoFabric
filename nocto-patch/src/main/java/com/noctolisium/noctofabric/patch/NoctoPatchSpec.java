package com.noctolisium.noctofabric.patch;

import java.util.List;

/**
 * Неизменяемая модель описаний патчей NoctoPatch (.noctopatch и @NoctoPatch).
 */
public final class NoctoPatchSpec {
    private NoctoPatchSpec() {}

    public enum HookPosition {
        BEFORE,
        AFTER
    }

    public record HookOp(
            HookPosition position,
            String targetMethod,
            String targetDescriptor,
            String hookOwnerInternal,
            String hookMethodName
    ) {
        public boolean matchesMethod(String name, String descriptor) {
            boolean nameOk = "*".equals(targetMethod) || targetMethod.equals(name);
            boolean descOk = "*".equals(targetDescriptor) || targetDescriptor.equals(descriptor);
            return nameOk && descOk;
        }
    }

    public record ConstIntOp(
            String targetMethod,
            int fromValue,
            int toValue
    ) {
        public boolean matchesMethod(String name) {
            return "*".equals(targetMethod) || targetMethod.equals(name);
        }
    }

    public record ConstDoubleOp(
            String targetMethod,
            double fromValue,
            double toValue
    ) {
        public boolean matchesMethod(String name) {
            return "*".equals(targetMethod) || targetMethod.equals(name);
        }
    }

    public record RedirectStaticOp(
            String targetMethod,
            String origOwnerInternal,
            String origMethodName,
            String descriptor,
            String hookOwnerInternal,
            String hookMethodName
    ) {
        public boolean matchesMethod(String name) {
            return "*".equals(targetMethod) || targetMethod.equals(name);
        }
    }

    public record AddFieldOp(
            String fieldName,
            String fieldDescriptor
    ) {}

    public record PatchUnit(
            String id,
            String source,
            String targetClassInternal,
            int priority,
            boolean optional,
            List<HookOp> hooks,
            List<ConstIntOp> intConsts,
            List<ConstDoubleOp> doubleConsts,
            List<RedirectStaticOp> staticRedirects,
            List<AddFieldOp> addedFields
    ) {
        public int totalOps() {
            return hooks.size() + intConsts.size() + doubleConsts.size()
                    + staticRedirects.size() + addedFields.size();
        }
    }

    public static String toInternalName(String className) {
        if (className == null) return "";
        return className.trim().replace('.', '/');
    }
}
