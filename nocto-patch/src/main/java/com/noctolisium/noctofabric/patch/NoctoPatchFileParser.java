package com.noctolisium.noctofabric.patch;

import com.noctolisium.noctofabric.patch.NoctoPatchSpec.AddFieldOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.ConstDoubleOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.ConstIntOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookOp;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.HookPosition;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.PatchUnit;
import com.noctolisium.noctofabric.patch.NoctoPatchSpec.RedirectStaticOp;

import java.util.ArrayList;
import java.util.List;

/**
 * Парсер собственного декларативного формата файлов *.noctopatch.
 *
 * Пример синтаксиса:
 *   patch net.minecraft.world.effect.MobEffectInstance
 *     id noctofabric:effect_cap
 *     priority 100
 *     optional true
 *     replace_int * 255 -> 1000000
 *     add_field nocto$meta Ljava/lang/Object;
 *     before tick ()V -> com.example.Hooks#onTickStart
 *     after tick ()V -> com.example.Hooks#onTickEnd
 *     redirect_static * java.lang.System#currentTimeMillis ()J -> com.example.Hooks#now
 *   end
 */
public final class NoctoPatchFileParser {
    private NoctoPatchFileParser() {}

    public static List<PatchUnit> parse(String content, String sourceLabel) {
        List<PatchUnit> result = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return result;
        }

        String currentTarget = null;
        String currentId = null;
        int currentPriority = 100;
        boolean currentOptional = true;
        List<HookOp> hooks = new ArrayList<>();
        List<ConstIntOp> intConsts = new ArrayList<>();
        List<ConstDoubleOp> doubleConsts = new ArrayList<>();
        List<RedirectStaticOp> redirects = new ArrayList<>();
        List<AddFieldOp> fields = new ArrayList<>();

        String[] lines = content.split("\\R");
        int blockIndex = 0;

        for (int lineNo = 0; lineNo < lines.length; lineNo++) {
            String raw = stripComment(lines[lineNo]).trim();
            if (raw.isEmpty()) {
                continue;
            }

            if (raw.startsWith("patch ")) {
                if (currentTarget != null) {
                    result.add(buildUnit(currentId, sourceLabel, currentTarget, blockIndex++,
                            currentPriority, currentOptional, hooks, intConsts, doubleConsts, redirects, fields));
                }
                currentTarget = NoctoPatchSpec.toInternalName(raw.substring("patch ".length()).trim());
                currentId = null;
                currentPriority = 100;
                currentOptional = true;
                hooks = new ArrayList<>();
                intConsts = new ArrayList<>();
                doubleConsts = new ArrayList<>();
                redirects = new ArrayList<>();
                fields = new ArrayList<>();
                continue;
            }

            if (raw.equals("end")) {
                if (currentTarget != null) {
                    result.add(buildUnit(currentId, sourceLabel, currentTarget, blockIndex++,
                            currentPriority, currentOptional, hooks, intConsts, doubleConsts, redirects, fields));
                    currentTarget = null;
                }
                continue;
            }

            if (currentTarget == null) {
                continue;
            }

            try {
                if (raw.startsWith("id ")) {
                    currentId = raw.substring("id ".length()).trim();
                } else if (raw.startsWith("priority ")) {
                    currentPriority = Integer.parseInt(raw.substring("priority ".length()).trim());
                } else if (raw.startsWith("optional ")) {
                    currentOptional = Boolean.parseBoolean(raw.substring("optional ".length()).trim());
                } else if (raw.startsWith("before ") || raw.startsWith("after ")) {
                    HookPosition pos = raw.startsWith("before ") ? HookPosition.BEFORE : HookPosition.AFTER;
                    String body = raw.substring(pos == HookPosition.BEFORE ? 7 : 6).trim();
                    parseHook(pos, body, hooks);
                } else if (raw.startsWith("replace_int ")) {
                    parseReplaceInt(raw.substring("replace_int ".length()).trim(), intConsts);
                } else if (raw.startsWith("replace_double ")) {
                    parseReplaceDouble(raw.substring("replace_double ".length()).trim(), doubleConsts);
                } else if (raw.startsWith("redirect_static ")) {
                    parseRedirectStatic(raw.substring("redirect_static ".length()).trim(), redirects);
                } else if (raw.startsWith("add_field ")) {
                    String[] parts = raw.substring("add_field ".length()).trim().split("\\s+");
                    if (parts.length >= 2) {
                        fields.add(new AddFieldOp(parts[0], parts[1]));
                    }
                }
            } catch (Exception ex) {
                System.err.printf("[NoctoPatch] Ошибка разбора %s:%d ('%s'): %s%n",
                        sourceLabel, lineNo + 1, raw, ex.getMessage());
            }
        }

        if (currentTarget != null) {
            result.add(buildUnit(currentId, sourceLabel, currentTarget, blockIndex,
                    currentPriority, currentOptional, hooks, intConsts, doubleConsts, redirects, fields));
        }
        return result;
    }

    private static PatchUnit buildUnit(
            String id,
            String source,
            String targetInternal,
            int index,
            int priority,
            boolean optional,
            List<HookOp> hooks,
            List<ConstIntOp> intConsts,
            List<ConstDoubleOp> doubleConsts,
            List<RedirectStaticOp> redirects,
            List<AddFieldOp> fields
    ) {
        String effectiveId = (id != null && !id.isBlank()) ? id : (source + "#" + index);
        return new PatchUnit(
                effectiveId,
                source,
                targetInternal,
                priority,
                optional,
                List.copyOf(hooks),
                List.copyOf(intConsts),
                List.copyOf(doubleConsts),
                List.copyOf(redirects),
                List.copyOf(fields)
        );
    }

    private static void parseHook(HookPosition pos, String body, List<HookOp> out) {
        String[] lr = body.split("->", 2);
        if (lr.length != 2) return;
        String[] left = lr[0].trim().split("\\s+");
        String right = lr[1].trim();
        int hash = right.indexOf('#');
        if (left.length < 1 || hash <= 0) return;

        String methodName = left[0];
        String descriptor = left.length >= 2 ? left[1] : "*";
        String hookOwner = NoctoPatchSpec.toInternalName(right.substring(0, hash));
        String hookMethod = right.substring(hash + 1).trim();
        out.add(new HookOp(pos, methodName, descriptor, hookOwner, hookMethod));
    }

    private static void parseReplaceInt(String body, List<ConstIntOp> out) {
        String[] lr = body.split("->", 2);
        if (lr.length != 2) return;
        String[] left = lr[0].trim().split("\\s+");
        if (left.length < 2) return;
        String method = left[0];
        int from = Integer.parseInt(left[1]);
        int to = Integer.parseInt(lr[1].trim());
        out.add(new ConstIntOp(method, from, to));
    }

    private static void parseReplaceDouble(String body, List<ConstDoubleOp> out) {
        String[] lr = body.split("->", 2);
        if (lr.length != 2) return;
        String[] left = lr[0].trim().split("\\s+");
        if (left.length < 2) return;
        String method = left[0];
        double from = Double.parseDouble(left[1]);
        double to = Double.parseDouble(lr[1].trim());
        out.add(new ConstDoubleOp(method, from, to));
    }

    private static void parseRedirectStatic(String body, List<RedirectStaticOp> out) {
        String[] lr = body.split("->", 2);
        if (lr.length != 2) return;
        String[] left = lr[0].trim().split("\\s+");
        String right = lr[1].trim();
        int rightHash = right.indexOf('#');
        if (left.length < 3 || rightHash <= 0) return;

        String targetMethod = left[0];
        String origTarget = left[1];
        int origHash = origTarget.indexOf('#');
        if (origHash <= 0) return;

        String origOwner = NoctoPatchSpec.toInternalName(origTarget.substring(0, origHash));
        String origMethod = origTarget.substring(origHash + 1).trim();
        String desc = left[2];
        String hookOwner = NoctoPatchSpec.toInternalName(right.substring(0, rightHash));
        String hookMethod = right.substring(rightHash + 1).trim();
        out.add(new RedirectStaticOp(targetMethod, origOwner, origMethod, desc, hookOwner, hookMethod));
    }

    private static String stripComment(String line) {
        int idx = line.indexOf("//");
        if (idx >= 0) {
            line = line.substring(0, idx);
        }
        String trimmed = line.trim();
        if (trimmed.startsWith("#")) {
            return "";
        }
        return line;
    }
}
