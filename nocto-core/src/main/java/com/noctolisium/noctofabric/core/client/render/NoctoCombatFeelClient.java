package com.noctolisium.noctofabric.core.client.render;

import com.noctolisium.noctofabric.api.combat.CombatFeelImpulse;
import com.noctolisium.noctofabric.api.combat.TelegraphSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.DustParticleOptions;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Клиентский движок боевой «отдачи» (Hitstop, Camera Shake, FOV-рывок)
 * и проекции 3D-телеграфов атак на землю (совместим с Vanilla и Sodium/Vulkan).
 */
public final class NoctoCombatFeelClient {
    private static volatile long hitstopUntilMs = 0L;
    private static volatile long shakeUntilMs = 0L;
    private static volatile long shakeDurationMs = 1L;
    private static volatile float shakeBaseIntensity = 0.0f;
    private static volatile float fovKickCurrent = 0.0f;

    private static final List<ActiveTelegraph> TELEGRAPHS = new CopyOnWriteArrayList<>();

    private NoctoCombatFeelClient() {}

    public static void triggerImpulse(CombatFeelImpulse impulse) {
        if (impulse == null) {
            return;
        }
        long now = System.currentTimeMillis();
        if (impulse.hitstopMs() > 0) {
            hitstopUntilMs = Math.max(hitstopUntilMs, now + impulse.hitstopMs());
        }
        if (impulse.shakeIntensity() > 0.0f && impulse.shakeDurationMs() > 0) {
            shakeBaseIntensity = Math.max(shakeBaseIntensity, impulse.shakeIntensity());
            shakeDurationMs = Math.max(1L, impulse.shakeDurationMs());
            shakeUntilMs = Math.max(shakeUntilMs, now + impulse.shakeDurationMs());
        }
        if (impulse.fovKickDeg() != 0.0f) {
            fovKickCurrent = Math.clamp(fovKickCurrent + impulse.fovKickDeg(), -25.0f, 25.0f);
        }
    }

    public static void spawnTelegraph(TelegraphSpec spec) {
        if (spec == null) {
            return;
        }
        TELEGRAPHS.removeIf(t -> t.spec.id().equals(spec.id()));
        TELEGRAPHS.add(new ActiveTelegraph(spec, spec.durationTicks()));
    }

    public static void tickClient(Minecraft mc) {
        if (mc == null || mc.level == null) {
            return;
        }

        // Плавное затухание FOV-рывка
        if (Math.abs(fovKickCurrent) > 0.05f) {
            fovKickCurrent *= 0.78f;
        } else {
            fovKickCurrent = 0.0f;
        }

        // Применение лёгкой тряски камеры игрока во время активного Camera Shake
        long now = System.currentTimeMillis();
        if (now < shakeUntilMs && mc.player != null) {
            float progress = (float) (shakeUntilMs - now) / (float) Math.max(1L, shakeDurationMs);
            float amp = shakeBaseIntensity * Math.clamp(progress, 0.0f, 1.0f);
            float dyaw = (ThreadLocalRandom.current().nextFloat() - 0.5f) * 2.0f * amp;
            float dpitch = (ThreadLocalRandom.current().nextFloat() - 0.5f) * 1.4f * amp;
            mc.player.setYRot(mc.player.getYRot() + dyaw);
            mc.player.setXRot(Math.clamp(mc.player.getXRot() + dpitch, -90.0f, 90.0f));
        } else {
            shakeBaseIntensity = 0.0f;
        }

        // Проекция активных 3D-телеграфов атак
        if (!TELEGRAPHS.isEmpty()) {
            ClientLevel level = mc.level;
            Iterator<ActiveTelegraph> it = TELEGRAPHS.iterator();
            while (it.hasNext()) {
                ActiveTelegraph at = it.next();
                renderTelegraphParticles(level, at.spec);
                at.ticksLeft--;
                if (at.ticksLeft <= 0) {
                    TELEGRAPHS.remove(at);
                }
            }
        }
    }

    public static boolean isInHitstop() {
        return System.currentTimeMillis() < hitstopUntilMs;
    }

    public static float currentFovKickDeg() {
        return fovKickCurrent;
    }

    public static int activeTelegraphCount() {
        return TELEGRAPHS.size();
    }

    public static void clearAll() {
        TELEGRAPHS.clear();
        hitstopUntilMs = 0L;
        shakeUntilMs = 0L;
        shakeBaseIntensity = 0.0f;
        fovKickCurrent = 0.0f;
    }

    private static void renderTelegraphParticles(ClientLevel level, TelegraphSpec s) {
        int rgb = s.argbColor() & 0x00FFFFFF;
        DustParticleOptions dust = new DustParticleOptions(rgb, 1.15f);
        double y = s.y() + 0.08;

        switch (s.shape()) {
            case CIRCLE -> spawnCircle(level, dust, s.x(), y, s.z(), s.radiusOrLength(), 20);
            case RING -> {
                spawnCircle(level, dust, s.x(), y, s.z(), s.radiusOrLength(), 24);
                if (s.widthOrInnerRadius() > 0.2f) {
                    spawnCircle(level, dust, s.x(), y, s.z(), s.widthOrInnerRadius(), 14);
                }
            }
            case CONE -> {
                double baseRad = Math.toRadians(s.yawDeg() + 90.0);
                double halfAngle = Math.toRadians(Math.max(5.0, s.angleDeg()) * 0.5);
                double r = Math.max(0.5, s.radiusOrLength());
                int steps = 12;
                for (int i = 0; i <= steps; i++) {
                    double a = baseRad - halfAngle + (2.0 * halfAngle * i / steps);
                    level.addParticle(dust, s.x() + Math.cos(a) * r, y, s.z() + Math.sin(a) * r, 0, 0, 0);
                }
                for (int i = 1; i <= 5; i++) {
                    double d = r * i / 5.0;
                    level.addParticle(dust, s.x() + Math.cos(baseRad - halfAngle) * d, y, s.z() + Math.sin(baseRad - halfAngle) * d, 0, 0, 0);
                    level.addParticle(dust, s.x() + Math.cos(baseRad + halfAngle) * d, y, s.z() + Math.sin(baseRad + halfAngle) * d, 0, 0, 0);
                }
            }
            case BOX_LINE -> {
                double rad = Math.toRadians(s.yawDeg() + 90.0);
                double fx = Math.cos(rad);
                double fz = Math.sin(rad);
                double rx = -fz;
                double rz = fx;
                double len = Math.max(1.0, s.radiusOrLength());
                double halfW = Math.max(0.4, s.widthOrInnerRadius() * 0.5);
                int steps = Math.min(20, Math.max(4, (int) (len * 2)));
                for (int i = 0; i <= steps; i++) {
                    double d = len * i / steps;
                    double cx = s.x() + fx * d;
                    double cz = s.z() + fz * d;
                    level.addParticle(dust, cx + rx * halfW, y, cz + rz * halfW, 0, 0, 0);
                    level.addParticle(dust, cx - rx * halfW, y, cz - rz * halfW, 0, 0, 0);
                }
            }
        }
    }

    private static void spawnCircle(ClientLevel level, DustParticleOptions dust, double cx, double y, double cz, double r, int pts) {
        double radius = Math.max(0.4, r);
        double step = (Math.PI * 2.0) / pts;
        for (int i = 0; i < pts; i++) {
            double a = i * step;
            level.addParticle(dust, cx + Math.cos(a) * radius, y, cz + Math.sin(a) * radius, 0, 0, 0);
        }
    }

    private static final class ActiveTelegraph {
        final TelegraphSpec spec;
        int ticksLeft;

        ActiveTelegraph(TelegraphSpec spec, int ticksLeft) {
            this.spec = spec;
            this.ticksLeft = ticksLeft;
        }
    }
}
