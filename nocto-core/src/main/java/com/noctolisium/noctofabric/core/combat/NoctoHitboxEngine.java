package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * 1-строчный ядровый движок 3D-хитбоксов AoE поверх Rust FFM (nocto_hitbox_query_batch).
 * Поддерживает повёрнутый OBB (размашистые удары/лучи), конус/сектор (веерные скиллы) и полое кольцо (ударные волны боссов).
 */
public final class NoctoHitboxEngine {
    public static final int SHAPE_OBB = 0;
    public static final int SHAPE_CONE = 1;
    public static final int SHAPE_RING = 2;

    private NoctoHitboxEngine() {}

    /**
     * Поиск всех живых целей внутри повёрнутого 3D-параллелепипеда (OBB).
     */
    public static List<LivingEntity> findInObb(
            ServerLevel level,
            Vec3 center,
            float yawDeg,
            float pitchDeg,
            double halfX,
            double halfY,
            double halfZ,
            Entity exclude
    ) {
        if (level == null || center == null) {
            return List.of();
        }
        double bound = Math.sqrt(halfX * halfX + halfY * halfY + halfZ * halfZ) + 2.0;
        List<LivingEntity> candidates = broadPhase(level, center, bound, bound, exclude);
        if (candidates.isEmpty()) {
            return List.of();
        }
        double yawRad = Math.toRadians(yawDeg);
        double pitchRad = Math.toRadians(pitchDeg);
        return filterByNativeBatch(
                candidates, SHAPE_OBB,
                center.x, center.y, center.z,
                halfX, halfY, halfZ, yawRad, pitchRad
        );
    }

    /**
     * Поиск всех живых целей внутри горизонтального конуса/сектора удара.
     */
    public static List<LivingEntity> findInCone(
            ServerLevel level,
            Vec3 origin,
            float yawDeg,
            double range,
            double totalAngleDeg,
            double verticalHalfHeight,
            Entity exclude
    ) {
        if (level == null || origin == null || range <= 0.0) {
            return List.of();
        }
        List<LivingEntity> candidates = broadPhase(level, origin, range + 2.0, verticalHalfHeight + 2.0, exclude);
        if (candidates.isEmpty()) {
            return List.of();
        }
        // В Minecraft yaw=0 смотрит на +Z, yaw=90 на -X
        double yawRad = Math.toRadians(yawDeg);
        double dirX = -Math.sin(yawRad);
        double dirZ = Math.cos(yawRad);
        double cosHalfAngle = Math.cos(Math.toRadians(Math.clamp(totalAngleDeg * 0.5, 1.0, 180.0)));

        return filterByNativeBatch(
                candidates, SHAPE_CONE,
                origin.x, origin.y, origin.z,
                dirX, dirZ, range, cosHalfAngle, verticalHalfHeight
        );
    }

    /**
     * Поиск всех живых целей внутри полого кольца (безопасно внутри innerRadius и снаружи outerRadius).
     */
    public static List<LivingEntity> findInRing(
            ServerLevel level,
            Vec3 center,
            double innerRadius,
            double outerRadius,
            double minYOffset,
            double maxYOffset,
            Entity exclude
    ) {
        if (level == null || center == null || outerRadius <= 0.0) {
            return List.of();
        }
        double yHalf = Math.max(Math.abs(minYOffset), Math.abs(maxYOffset)) + 2.0;
        List<LivingEntity> candidates = broadPhase(level, center, outerRadius + 2.0, yHalf, exclude);
        if (candidates.isEmpty()) {
            return List.of();
        }
        return filterByNativeBatch(
                candidates, SHAPE_RING,
                center.x, center.y, center.z,
                Math.max(0.0, innerRadius), outerRadius, minYOffset, maxYOffset, 0.0
        );
    }

    private static List<LivingEntity> broadPhase(
            ServerLevel level,
            Vec3 center,
            double xzRadius,
            double yRadius,
            Entity exclude
    ) {
        AABB box = new AABB(
                center.x - xzRadius, center.y - yRadius, center.z - xzRadius,
                center.x + xzRadius, center.y + yRadius, center.z + xzRadius
        );
        return level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && e != exclude);
    }

    private static List<LivingEntity> filterByNativeBatch(
            List<LivingEntity> candidates,
            int shapeKind,
            double ox, double oy, double oz,
            double p0, double p1, double p2, double p3, double p4
    ) {
        int n = candidates.size();
        double[] packed = new double[n * 5];
        for (int i = 0; i < n; i++) {
            LivingEntity e = candidates.get(i);
            int base = i * 5;
            packed[base]     = e.getX();
            packed[base + 1] = e.getY();
            packed[base + 2] = e.getZ();
            packed[base + 3] = e.getBbWidth() * 0.5;
            packed[base + 4] = e.getBbHeight();
        }

        byte[] hits = NoctoNativeBridge.queryHitboxBatch(
                shapeKind, ox, oy, oz, p0, p1, p2, p3, p4, packed, n
        );

        List<LivingEntity> result = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (hits[i] != 0) {
                result.add(candidates.get(i));
            }
        }
        return result;
    }
}
