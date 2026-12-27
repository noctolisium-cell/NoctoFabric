package com.noctolisium.noctofabric.api.combat;

/**
 * Импульс боевой «отдачи» для клиента: Hitstop (микро-заморозка удара), Camera Shake и FOV-рывок.
 */
public record CombatFeelImpulse(
        int hitstopMs,
        float shakeIntensity,
        int shakeDurationMs,
        float fovKickDeg
) {
    public CombatFeelImpulse {
        hitstopMs = Math.clamp(hitstopMs, 0, 150);
        shakeIntensity = Math.clamp(shakeIntensity, 0.0f, 5.0f);
        shakeDurationMs = Math.clamp(shakeDurationMs, 0, 2000);
        fovKickDeg = Math.clamp(fovKickDeg, -25.0f, 25.0f);
    }

    public static CombatFeelImpulse heavyHit() {
        return new CombatFeelImpulse(45, 0.85f, 220, 4.5f);
    }

    public static CombatFeelImpulse critHit() {
        return new CombatFeelImpulse(30, 0.55f, 160, 3.0f);
    }

    public static CombatFeelImpulse bossSlam() {
        return new CombatFeelImpulse(65, 1.4f, 360, 7.0f);
    }
}
