package com.noctolisium.noctofabric.core.nativebridge;

import java.io.IOException;
import java.io.InputStream;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandle;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;

/**
 * Универсальный кроссплатформенный мост Java 25 FFM API <-> Rust (nocto_core).
 * Порядок поиска нативной библиотеки:
 *  1) Явный путь через -Dnocto.native.path=... (кастомный лаунчер / выделенный сервер);
 *  2) Локальная папка natives/ или target/release/ (режим разработки);
 *  3) Автораспаковка вшитой в JAR библиотеки из /natives/<os>-<arch>/ (обычная установка в mods/);
 *  4) Безопасный Java-fallback без краша, если платформа не поддерживается или FFM ограничен.
 */
public final class NoctoNativeBridge {
    private static final SecureRandom FALLBACK_CSPRNG = new SecureRandom();

    private static volatile boolean loaded = false;
    private static Arena sharedArena;
    private static MethodHandle fnVersion;
    private static MethodHandle fnCsprngU64;
    private static MethodHandle fnComputeDamage;
    private static MethodHandle fnGachaRoll;
    private static MethodHandle fnUpscalerProbe;
    private static MethodHandle fnHaltonJitter;
    private static MethodHandle fnHitboxQueryBatch;
    private static MethodHandle fnZoneQueryPoint;

    public static final StructLayout DAMAGE_INPUT_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_DOUBLE.withName("raw_amount"),
            ValueLayout.JAVA_INT.withName("damage_type_id"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_DOUBLE.withName("defense"),
            ValueLayout.JAVA_DOUBLE.withName("resistance_pct"),
            ValueLayout.JAVA_DOUBLE.withName("armor_pen_pct"),
            ValueLayout.JAVA_DOUBLE.withName("flat_pen"),
            ValueLayout.JAVA_DOUBLE.withName("crit_chance"),
            ValueLayout.JAVA_DOUBLE.withName("crit_multiplier"),
            ValueLayout.JAVA_DOUBLE.withName("shield_amount")
    );

    public static final StructLayout DAMAGE_OUTPUT_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_DOUBLE.withName("final_hp_damage"),
            ValueLayout.JAVA_DOUBLE.withName("shield_absorbed"),
            ValueLayout.JAVA_DOUBLE.withName("remaining_shield"),
            ValueLayout.JAVA_BYTE.withName("was_crit"),
            MemoryLayout.paddingLayout(7)
    );

    public static final StructLayout GACHA_ROLL_OUTPUT_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_BYTE.withName("rarity"),
            ValueLayout.JAVA_BYTE.withName("won_featured"),
            MemoryLayout.paddingLayout(2),
            ValueLayout.JAVA_INT.withName("new_pity_5"),
            ValueLayout.JAVA_INT.withName("new_pity_4"),
            ValueLayout.JAVA_BYTE.withName("new_guaranteed_5"),
            MemoryLayout.paddingLayout(3)
    );

    public static final StructLayout HALTON_JITTER_OUTPUT_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_FLOAT.withName("jitter_px_x"),
            ValueLayout.JAVA_FLOAT.withName("jitter_px_y"),
            ValueLayout.JAVA_FLOAT.withName("proj_ndc_x"),
            ValueLayout.JAVA_FLOAT.withName("proj_ndc_y"),
            ValueLayout.JAVA_FLOAT.withName("mip_lod_bias"),
            ValueLayout.JAVA_INT.withName("phase_count")
    );

    public static final StructLayout HITBOX_QUERY_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_INT.withName("shape_kind"),
            MemoryLayout.paddingLayout(4),
            ValueLayout.JAVA_DOUBLE.withName("origin_x"),
            ValueLayout.JAVA_DOUBLE.withName("origin_y"),
            ValueLayout.JAVA_DOUBLE.withName("origin_z"),
            ValueLayout.JAVA_DOUBLE.withName("param0"),
            ValueLayout.JAVA_DOUBLE.withName("param1"),
            ValueLayout.JAVA_DOUBLE.withName("param2"),
            ValueLayout.JAVA_DOUBLE.withName("param3"),
            ValueLayout.JAVA_DOUBLE.withName("param4")
    );

    public static final StructLayout CANDIDATE_ENTITY_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_DOUBLE.withName("x"),
            ValueLayout.JAVA_DOUBLE.withName("y"),
            ValueLayout.JAVA_DOUBLE.withName("z"),
            ValueLayout.JAVA_DOUBLE.withName("radius"),
            ValueLayout.JAVA_DOUBLE.withName("height")
    );

    public static final StructLayout ZONE_BOX_LAYOUT = MemoryLayout.structLayout(
            ValueLayout.JAVA_DOUBLE.withName("min_x"),
            ValueLayout.JAVA_DOUBLE.withName("min_y"),
            ValueLayout.JAVA_DOUBLE.withName("min_z"),
            ValueLayout.JAVA_DOUBLE.withName("max_x"),
            ValueLayout.JAVA_DOUBLE.withName("max_y"),
            ValueLayout.JAVA_DOUBLE.withName("max_z"),
            ValueLayout.JAVA_INT.withName("shape"),
            ValueLayout.JAVA_INT.withName("priority"),
            ValueLayout.JAVA_INT.withName("flags_mask"),
            ValueLayout.JAVA_INT.withName("zone_index")
    );

    public record NativeDamageResult(double finalHpDamage, double shieldAbsorbed, double remainingShield, boolean crit) {}

    public record NativeGachaRollResult(int rarity, boolean wonFeatured, int newPity5, int newPity4, boolean newGuaranteed5) {}

    public record HaltonJitterResult(float jitterPxX, float jitterPxY, float projNdcX, float projNdcY, float mipLodBias, int phaseCount) {}

    public static synchronized boolean init() {
        if (loaded) {
            return true;
        }

        Path libPath = resolveOrExtractLibrary();
        if (libPath == null || !Files.exists(libPath)) {
            System.out.println("[NoctoNativeBridge] Нативный бинарник nocto_core не найден — включён чистый Java-fallback.");
            return false;
        }

        try {
            sharedArena = Arena.ofShared();
            SymbolLookup lookup = SymbolLookup.libraryLookup(libPath, sharedArena);
            Linker linker = Linker.nativeLinker();

            fnVersion = linker.downcallHandle(
                    lookup.find("nocto_native_version").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT)
            );
            fnCsprngU64 = linker.downcallHandle(
                    lookup.find("nocto_csprng_u64").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_LONG)
            );
            fnComputeDamage = linker.downcallHandle(
                    lookup.find("nocto_compute_damage").orElseThrow(),
                    FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            );
            fnGachaRoll = linker.downcallHandle(
                    lookup.find("nocto_gacha_roll").orElseThrow(),
                    FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_BYTE,
                            ValueLayout.JAVA_DOUBLE,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS
                    )
            );

            fnUpscalerProbe = lookup.find("nocto_upscaler_probe_runtimes")
                    .map(sym -> linker.downcallHandle(sym, FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.JAVA_INT)))
                    .orElse(null);
            fnHaltonJitter = lookup.find("nocto_upscaler_halton_jitter")
                    .map(sym -> linker.downcallHandle(sym, FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS
                    )))
                    .orElse(null);
            fnHitboxQueryBatch = lookup.find("nocto_hitbox_query_batch")
                    .map(sym -> linker.downcallHandle(sym, FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS
                    )))
                    .orElse(null);
            fnZoneQueryPoint = lookup.find("nocto_zone_query_point")
                    .map(sym -> linker.downcallHandle(sym, FunctionDescriptor.of(
                            ValueLayout.JAVA_INT,
                            ValueLayout.JAVA_DOUBLE,
                            ValueLayout.JAVA_DOUBLE,
                            ValueLayout.JAVA_DOUBLE,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT,
                            ValueLayout.ADDRESS,
                            ValueLayout.JAVA_INT
                    )))
                    .orElse(null);

            int nativeVer = (int) fnVersion.invokeExact();
            loaded = true;
            System.out.printf("[NoctoNativeBridge] Подключено нативное Rust-ядро (%s), ABI v%d%n",
                    libPath.getFileName(), nativeVer);
            return true;
        } catch (Throwable t) {
            System.err.println("[NoctoNativeBridge] Переход на Java-fallback (причина: " + t.getMessage() + ")");
            return false;
        }
    }

    public static boolean isLoaded() {
        return loaded;
    }

    public static long nextCsprngLong() {
        if (!loaded) {
            return FALLBACK_CSPRNG.nextLong();
        }
        try {
            return (long) fnCsprngU64.invokeExact();
        } catch (Throwable t) {
            throw new RuntimeException("Ошибка вызова nocto_csprng_u64", t);
        }
    }

    public static NativeDamageResult computeDamage(
            double rawAmount,
            int damageTypeId,
            double defense,
            double resistancePct,
            double armorPenPct,
            double flatPen,
            double critChance,
            double critMultiplier,
            double shieldAmount
    ) {
        if (!loaded) {
            double dmg = Math.max(0.0, rawAmount);
            boolean crit = false;
            if (damageTypeId != 99 && critChance > 0.0 && FALLBACK_CSPRNG.nextDouble() < Math.clamp(critChance, 0.0, 1.0)) {
                dmg *= Math.max(1.0, critMultiplier);
                crit = true;
            }
            if (damageTypeId != 99) {
                double effDef = Math.max(0.0, defense * (1.0 - Math.clamp(armorPenPct, 0.0, 1.0)) - flatPen);
                double defMult = 100.0 / (100.0 + effDef);
                double res = Math.clamp(resistancePct, -1.0, 0.90);
                double resMult = res < 0.0 ? 1.0 - (res * 0.5) : 1.0 - res;
                dmg *= defMult * resMult;
            }
            double absorbed = Math.min(dmg, Math.max(0.0, shieldAmount));
            return new NativeDamageResult(Math.max(0.0, dmg - absorbed), absorbed, Math.max(0.0, shieldAmount - absorbed), crit);
        }

        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment in = callArena.allocate(DAMAGE_INPUT_LAYOUT);
            MemorySegment out = callArena.allocate(DAMAGE_OUTPUT_LAYOUT);

            in.set(ValueLayout.JAVA_DOUBLE, 0, rawAmount);
            in.set(ValueLayout.JAVA_INT, 8, damageTypeId);
            in.set(ValueLayout.JAVA_DOUBLE, 16, defense);
            in.set(ValueLayout.JAVA_DOUBLE, 24, resistancePct);
            in.set(ValueLayout.JAVA_DOUBLE, 32, armorPenPct);
            in.set(ValueLayout.JAVA_DOUBLE, 40, flatPen);
            in.set(ValueLayout.JAVA_DOUBLE, 48, critChance);
            in.set(ValueLayout.JAVA_DOUBLE, 56, critMultiplier);
            in.set(ValueLayout.JAVA_DOUBLE, 64, shieldAmount);

            int rc = (int) fnComputeDamage.invokeExact(in, out);
            if (rc != 0) {
                throw new IllegalStateException("nocto_compute_damage вернул код ошибки " + rc);
            }

            double finalHp = out.get(ValueLayout.JAVA_DOUBLE, 0);
            double absorbed = out.get(ValueLayout.JAVA_DOUBLE, 8);
            double remShield = out.get(ValueLayout.JAVA_DOUBLE, 16);
            boolean crit = out.get(ValueLayout.JAVA_BYTE, 24) != 0;
            return new NativeDamageResult(finalHp, absorbed, remShield, crit);
        } catch (Throwable t) {
            throw new RuntimeException("Ошибка FFM-вызова nocto_compute_damage", t);
        }
    }

    public static NativeGachaRollResult rollGacha(
            int pity5,
            int pity4,
            boolean guaranteed5,
            double baseRate5,
            int softPityStart,
            int hardPity
    ) {
        if (!loaded) {
            return rollGachaFallback(pity5, pity4, guaranteed5, baseRate5, softPityStart, hardPity);
        }

        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment out = callArena.allocate(GACHA_ROLL_OUTPUT_LAYOUT);
            int rc = (int) fnGachaRoll.invokeExact(
                    pity5,
                    pity4,
                    (byte) (guaranteed5 ? 1 : 0),
                    baseRate5,
                    softPityStart,
                    hardPity,
                    out
            );
            if (rc != 0) {
                throw new IllegalStateException("nocto_gacha_roll вернул код ошибки " + rc);
            }

            int rarity = Byte.toUnsignedInt(out.get(ValueLayout.JAVA_BYTE, 0));
            boolean wonFeatured = out.get(ValueLayout.JAVA_BYTE, 1) != 0;
            int newPity5 = out.get(ValueLayout.JAVA_INT, 4);
            int newPity4 = out.get(ValueLayout.JAVA_INT, 8);
            boolean newGuaranteed5 = out.get(ValueLayout.JAVA_BYTE, 12) != 0;
            return new NativeGachaRollResult(rarity, wonFeatured, newPity5, newPity4, newGuaranteed5);
        } catch (Throwable t) {
            throw new RuntimeException("Ошибка FFM-вызова nocto_gacha_roll", t);
        }
    }

    public static int probeUpscalerRuntimes(Path upscalerDir) {
        if (!loaded || fnUpscalerProbe == null) {
            // Безопасный Java-fallback: проверяем наличие файлов DLL в папке upscalers/
            int mask = 1; // CAP_VULKAN_RUNTIME
            if (upscalerDir != null && Files.isDirectory(upscalerDir)) {
                if (Files.exists(upscalerDir.resolve("sl.interposer.dll"))) mask |= (1 << 2);
                if (Files.exists(upscalerDir.resolve("nvngx_dlss.dll"))) mask |= (1 << 3);
                if (Files.exists(upscalerDir.resolve("nvngx_dlssg.dll"))) mask |= (1 << 4);
                if (Files.exists(upscalerDir.resolve("amd_fidelityfx_vk.dll"))) mask |= (1 << 5);
                if (Files.exists(upscalerDir.resolve("amd_fidelityfx_dx12.dll"))) mask |= (1 << 6);
                if (Files.exists(upscalerDir.resolve("libxess.dll"))) mask |= (1 << 7);
                if (Files.exists(upscalerDir.resolve("libxess_fg.dll"))) mask |= (1 << 8);
            }
            return mask;
        }
        try (Arena callArena = Arena.ofConfined()) {
            byte[] bytes = upscalerDir != null
                    ? upscalerDir.toAbsolutePath().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)
                    : new byte[0];
            MemorySegment seg = bytes.length > 0 ? callArena.allocateFrom(ValueLayout.JAVA_BYTE, bytes) : MemorySegment.NULL;
            return (int) fnUpscalerProbe.invokeExact(seg, bytes.length);
        } catch (Throwable t) {
            return 1;
        }
    }

    public static HaltonJitterResult computeHaltonJitter(int frameIndex, int renderW, int renderH, int displayW, int displayH) {
        if (!loaded || fnHaltonJitter == null) {
            return computeHaltonFallback(frameIndex, renderW, renderH, displayW, displayH);
        }
        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment out = callArena.allocate(HALTON_JITTER_OUTPUT_LAYOUT);
            int rc = (int) fnHaltonJitter.invokeExact(frameIndex, renderW, renderH, displayW, displayH, out);
            if (rc != 0) {
                return computeHaltonFallback(frameIndex, renderW, renderH, displayW, displayH);
            }
            return new HaltonJitterResult(
                    out.get(ValueLayout.JAVA_FLOAT, 0),
                    out.get(ValueLayout.JAVA_FLOAT, 4),
                    out.get(ValueLayout.JAVA_FLOAT, 8),
                    out.get(ValueLayout.JAVA_FLOAT, 12),
                    out.get(ValueLayout.JAVA_FLOAT, 16),
                    out.get(ValueLayout.JAVA_INT, 20)
            );
        } catch (Throwable t) {
            return computeHaltonFallback(frameIndex, renderW, renderH, displayW, displayH);
        }
    }

    private static HaltonJitterResult computeHaltonFallback(int frameIndex, int renderW, int renderH, int displayW, int displayH) {
        float rw = Math.max(64, renderW);
        float rh = Math.max(64, renderH);
        float dw = Math.max(64, displayW);
        float ratio = Math.max(1.0f, dw / rw);
        int phaseCount = Math.clamp((int) Math.ceil(8.0f * ratio * ratio), 8, 64);
        int idx = Math.floorMod(frameIndex, phaseCount) + 1;
        float jx = halton(idx, 2) - 0.5f;
        float jy = halton(idx, 3) - 0.5f;
        float mipBias = (float) (Math.log(rw / dw) / Math.log(2.0) - 1.0);
        return new HaltonJitterResult(jx, jy, (2.0f * jx) / rw, (2.0f * jy) / rh, mipBias, phaseCount);
    }

    private static float halton(int index, int base) {
        float f = 1.0f;
        float r = 0.0f;
        int i = index;
        while (i > 0) {
            f /= base;
            r += f * (i % base);
            i /= base;
        }
        return r;
    }

    /**
     * Пакетная проверка 3D-хитбоксов (0=OBB, 1=CONE, 2=RING) в Rust off-heap с Java-fallback.
     * packedCandidates: [x, y, z, radius, height] * count.
     */
    public static byte[] queryHitboxBatch(
            int shapeKind,
            double ox, double oy, double oz,
            double p0, double p1, double p2, double p3, double p4,
            double[] packedCandidates,
            int count
    ) {
        if (count <= 0) {
            return new byte[0];
        }
        if (!loaded || fnHitboxQueryBatch == null) {
            return queryHitboxFallback(shapeKind, ox, oy, oz, p0, p1, p2, p3, p4, packedCandidates, count);
        }
        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment querySeg = callArena.allocate(HITBOX_QUERY_LAYOUT);
            querySeg.set(ValueLayout.JAVA_INT, 0, shapeKind);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 8, ox);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 16, oy);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 24, oz);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 32, p0);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 40, p1);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 48, p2);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 56, p3);
            querySeg.set(ValueLayout.JAVA_DOUBLE, 64, p4);

            MemorySegment candSeg = callArena.allocate(CANDIDATE_ENTITY_LAYOUT, count);
            for (int i = 0; i < count; i++) {
                long offset = i * CANDIDATE_ENTITY_LAYOUT.byteSize();
                int base = i * 5;
                candSeg.set(ValueLayout.JAVA_DOUBLE, offset, packedCandidates[base]);
                candSeg.set(ValueLayout.JAVA_DOUBLE, offset + 8, packedCandidates[base + 1]);
                candSeg.set(ValueLayout.JAVA_DOUBLE, offset + 16, packedCandidates[base + 2]);
                candSeg.set(ValueLayout.JAVA_DOUBLE, offset + 24, packedCandidates[base + 3]);
                candSeg.set(ValueLayout.JAVA_DOUBLE, offset + 32, packedCandidates[base + 4]);
            }

            MemorySegment hitsSeg = callArena.allocate(ValueLayout.JAVA_BYTE, count);
            int rc = (int) fnHitboxQueryBatch.invokeExact(querySeg, candSeg, count, hitsSeg);
            if (rc < 0) {
                return queryHitboxFallback(shapeKind, ox, oy, oz, p0, p1, p2, p3, p4, packedCandidates, count);
            }
            return hitsSeg.toArray(ValueLayout.JAVA_BYTE);
        } catch (Throwable t) {
            return queryHitboxFallback(shapeKind, ox, oy, oz, p0, p1, p2, p3, p4, packedCandidates, count);
        }
    }

    private static byte[] queryHitboxFallback(
            int shapeKind,
            double ox, double oy, double oz,
            double p0, double p1, double p2, double p3, double p4,
            double[] packed,
            int count
    ) {
        byte[] hits = new byte[count];
        if (shapeKind == 0) { // OBB
            double sinY = Math.sin(-p3), cosY = Math.cos(-p3);
            double sinP = Math.sin(-p4), cosP = Math.cos(-p4);
            double hx = Math.max(0.0, p0), hy = Math.max(0.0, p1), hz = Math.max(0.0, p2);
            for (int i = 0; i < count; i++) {
                int b = i * 5;
                double x = packed[b], y = packed[b + 1], z = packed[b + 2], r = packed[b + 3], h = packed[b + 4];
                double dx = x - ox, dy = (y + h * 0.5) - oy, dz = z - oz;
                double rx1 = dx * cosY - dz * sinY;
                double rz1 = dx * sinY + dz * cosY;
                double ry2 = dy * cosP - rz1 * sinP;
                double rz2 = dy * sinP + rz1 * cosP;
                if (Math.abs(rx1) <= hx + r && Math.abs(ry2) <= hy + h * 0.5 && Math.abs(rz2) <= hz + r) {
                    hits[i] = 1;
                }
            }
        } else if (shapeKind == 1) { // CONE
            double dirX = p0, dirZ = p1, maxR = Math.max(0.0, p2);
            double cosHalf = Math.clamp(p3, -1.0, 1.0), halfH = Math.max(0.1, p4);
            for (int i = 0; i < count; i++) {
                int b = i * 5;
                double x = packed[b], y = packed[b + 1], z = packed[b + 2], r = packed[b + 3], h = packed[b + 4];
                if ((y + h) < oy - halfH || y > oy + halfH) continue;
                double dx = x - ox, dz = z - oz;
                double distSq = dx * dx + dz * dz;
                double reach = maxR + r;
                if (distSq > reach * reach) continue;
                if (distSq <= r * r + 1e-6) { hits[i] = 1; continue; }
                double dist = Math.sqrt(distSq);
                double dot = (dx * dirX + dz * dirZ) / dist;
                if (dot + Math.min(r / dist, 0.5) >= cosHalf) hits[i] = 1;
            }
        } else if (shapeKind == 2) { // RING
            double innerR = Math.max(0.0, p0), outerR = Math.max(innerR, p1);
            double minY = oy + p2, maxY = oy + p3;
            for (int i = 0; i < count; i++) {
                int b = i * 5;
                double x = packed[b], y = packed[b + 1], z = packed[b + 2], r = packed[b + 3], h = packed[b + 4];
                if ((y + h) < minY || y > maxY) continue;
                double dist = Math.hypot(x - ox, z - oz);
                if (dist + r >= innerR && dist - r <= outerR) hits[i] = 1;
            }
        }
        return hits;
    }

    /**
     * Пакетный off-heap поиск всех зон, содержащих точку (px, py, pz), отсортированных по убыванию priority.
     */
    public static int[] queryPointZones(
            double px,
            double py,
            double pz,
            java.util.List<com.noctolisium.noctofabric.api.world.ZoneDefinition> zones
    ) {
        if (zones == null || zones.isEmpty()) {
            return new int[0];
        }
        int count = zones.size();
        int maxOut = Math.min(64, count);
        if (!loaded || fnZoneQueryPoint == null) {
            java.util.List<int[]> matched = new java.util.ArrayList<>();
            for (int i = 0; i < count; i++) {
                var z = zones.get(i);
                if (z.containsPointJava(px, py, pz)) {
                    matched.add(new int[]{z.priority(), i});
                }
            }
            matched.sort((a, b) -> Integer.compare(b[0], a[0]));
            int n = Math.min(maxOut, matched.size());
            int[] out = new int[n];
            for (int i = 0; i < n; i++) {
                out[i] = matched.get(i)[1];
            }
            return out;
        }

        try (Arena callArena = Arena.ofConfined()) {
            MemorySegment zoneArr = callArena.allocate(ZONE_BOX_LAYOUT, count);
            MemorySegment outArr = callArena.allocate(ValueLayout.JAVA_INT, maxOut);
            long stride = ZONE_BOX_LAYOUT.byteSize();
            for (int i = 0; i < count; i++) {
                var z = zones.get(i);
                long base = i * stride;
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 0, z.minX());
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 8, z.minY());
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 16, z.minZ());
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 24, z.maxX());
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 32, z.maxY());
                zoneArr.set(ValueLayout.JAVA_DOUBLE, base + 40, z.maxZ());
                zoneArr.set(ValueLayout.JAVA_INT, base + 48, z.shape().nativeId());
                zoneArr.set(ValueLayout.JAVA_INT, base + 52, z.priority());
                zoneArr.set(ValueLayout.JAVA_INT, base + 56, z.flagsMask());
                zoneArr.set(ValueLayout.JAVA_INT, base + 60, i);
            }
            int found = (int) fnZoneQueryPoint.invokeExact(px, py, pz, zoneArr, count, outArr, maxOut);
            if (found <= 0) {
                return new int[0];
            }
            int[] res = new int[Math.min(found, maxOut)];
            for (int i = 0; i < res.length; i++) {
                res[i] = outArr.getAtIndex(ValueLayout.JAVA_INT, i);
            }
            return res;
        } catch (Throwable t) {
            throw new RuntimeException("Ошибка вызова nocto_zone_query_point", t);
        }
    }

    private static NativeGachaRollResult rollGachaFallback(
            int pity5,
            int pity4,
            boolean guaranteed5,
            double baseRate5,
            int softPityStart,
            int hardPity
    ) {
        int nextPity5 = pity5 + 1;
        int nextPity4 = pity4 + 1;

        double rate5;
        if (nextPity5 >= hardPity) {
            rate5 = 1.0;
        } else if (nextPity5 >= softPityStart) {
            int steps = nextPity5 - softPityStart + 1;
            rate5 = Math.min(1.0, baseRate5 + steps * 0.06);
        } else {
            rate5 = Math.clamp(baseRate5, 0.0, 1.0);
        }

        double roll = FALLBACK_CSPRNG.nextDouble();
        if (roll < rate5) {
            boolean wonFeatured = guaranteed5 || FALLBACK_CSPRNG.nextDouble() < 0.5;
            return new NativeGachaRollResult(5, wonFeatured, 0, nextPity4, !wonFeatured);
        }

        double rate4 = nextPity4 >= 10 ? 1.0 : 0.051;
        if (roll < Math.min(1.0, rate5 + rate4)) {
            return new NativeGachaRollResult(4, true, nextPity5, 0, guaranteed5);
        }

        return new NativeGachaRollResult(3, false, nextPity5, nextPity4, guaranteed5);
    }

    private static Path resolveOrExtractLibrary() {
        String explicit = System.getProperty("nocto.native.path");
        if (explicit != null && !explicit.isBlank()) {
            return Path.of(explicit);
        }

        String platformTag = detectPlatformTag();
        String fileName = detectLibraryFileName();

        Path[] localCandidates = new Path[] {
                Path.of("natives", platformTag, fileName),
                Path.of("natives", fileName),
                Path.of("nocto-native", "target", "release", fileName),
                Path.of("..", "nocto-native", "target", "release", fileName)
        };
        for (Path p : localCandidates) {
            if (Files.exists(p)) {
                return p.toAbsolutePath().normalize();
            }
        }

        String[] resourceTags = platformTag.endsWith("-x64")
                ? new String[]{platformTag.replace("-x64", "-x86_64"), platformTag}
                : new String[]{platformTag};
        for (String tag : resourceTags) {
            String resourcePath = "/natives/" + tag + "/" + fileName;
            try (InputStream in = NoctoNativeBridge.class.getResourceAsStream(resourcePath)) {
                if (in == null) {
                    continue;
                }
                Path cacheDir = Path.of(System.getProperty("java.io.tmpdir"), "noctofabric-natives", tag);
                Files.createDirectories(cacheDir);
                Path extracted = cacheDir.resolve(fileName);
                Files.copy(in, extracted, StandardCopyOption.REPLACE_EXISTING);
                return extracted;
            } catch (IOException e) {
                System.err.println("[NoctoNativeBridge] Не удалось распаковать нативную библиотеку из JAR (" + resourcePath + "): " + e.getMessage());
            }
        }
        return null;
    }

    private static String detectPlatformTag() {
        String osRaw = System.getProperty("os.name", "").toLowerCase();
        String archRaw = System.getProperty("os.arch", "").toLowerCase();
        String os = osRaw.contains("win") ? "windows" : (osRaw.contains("mac") ? "macos" : "linux");
        String arch = (archRaw.contains("aarch64") || archRaw.contains("arm64")) ? "arm64" : "x64";
        return os + "-" + arch;
    }

    private static String detectLibraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            return "nocto_core.dll";
        }
        if (os.contains("mac")) {
            return "libnocto_core.dylib";
        }
        return "libnocto_core.so";
    }
}
