package com.noctolisium.noctofabric.api.render;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Встроенный в ядро NoctoFabric аналог настроек Sodium + Sodium Extra (самые востребованные игроками опции):
 * - гибкое управление частицами (общий переключатель, масштаб 0..100%, категории, чёрный список по ID частицы);
 * - управление туманом (общий, дальность, вода/лава/Незер/слепота/тьма);
 * - детали рендера (небо, звёзды, солнце/луна, облака и их высота до 384, погода, тени сущностей, лучи маяков);
 * - производительность (анимации текстур, отсечение граней чанков, дальность сущностей, FPS-оверлей, снижение FPS в фоне).
 */
public final class NoctoGraphicsConfig {
    // 1. Частицы (Sodium Extra)
    private static volatile boolean particlesEnabled = true;
    private static volatile float particleSpawnScale = 1.0f; // 0.0 .. 1.0
    private static volatile boolean rainSplashParticles = true;
    private static volatile boolean explosionParticles = true;
    private static volatile boolean waterParticles = true;
    private static volatile boolean smokeAndFireParticles = true;
    private static volatile boolean potionSwirlParticles = true;
    private static volatile boolean portalParticles = true;
    private static volatile boolean blockBreakParticles = true;
    private static volatile boolean ambientBiomeParticles = true;
    private static volatile boolean combatCritParticles = true;
    private static final Set<String> DISABLED_PARTICLE_IDS = ConcurrentHashMap.newKeySet();

    // 2. Туман (Sodium Extra)
    private static volatile boolean fogEnabled = true;
    private static volatile float fogDistanceMultiplier = 1.0f; // 0.5 .. 4.0
    private static volatile boolean waterFogEnabled = true;
    private static volatile boolean lavaFogEnabled = true;
    private static volatile boolean netherFogEnabled = true;
    private static volatile boolean blindnessFogEnabled = true;
    private static volatile boolean darknessFogEnabled = true;

    // 3. Детали и атмосфера (Sodium / Sodium Extra)
    private static volatile boolean skyEnabled = true;
    private static volatile boolean starsEnabled = true;
    private static volatile boolean sunMoonEnabled = true;
    private static volatile boolean cloudsEnabled = true;
    private static volatile int cloudHeight = 192; // 64 .. 960 (поддержка миров высотой 1024)
    private static volatile boolean weatherEnabled = true;
    private static volatile boolean entityShadowsEnabled = true;
    private static volatile boolean beaconBeamEnabled = true;
    private static volatile boolean itemFrameRendering = true;
    private static volatile boolean armorStandRendering = true;

    // 4. Анимации и производительность (Sodium)
    private static volatile boolean animatedTexturesEnabled = true;
    private static volatile boolean chunkFaceCulling = true;
    private static volatile boolean useFogOcclusion = true;
    private static volatile boolean entityDistanceCulling = true;
    private static volatile int maxEntityRenderDistance = 128; // блоки (для боссов расширяется NoctoTrackingConfig)
    private static volatile boolean showFpsOverlay = false;
    private static volatile boolean reduceFpsWhenUnfocused = true;
    private static volatile int unfocusedFpsLimit = 15;

    // 5. Встроенное динамическое освещение (режим FAST по умолчанию — плавно и без перегрева CPU)
    private static volatile DynamicLightMode dynamicLightMode = DynamicLightMode.FAST;
    private static volatile int dynamicLightMaxDistance = 48;
    private static volatile boolean dynamicLightWeaponGlow = true;

    // 6. Расширенная дальность прогрузки чанков (снимает ванильный потолок 32 -> до 127, лимит signed byte в сетевом пакете ClientInformation)
    private static volatile int maxRenderDistance = 64;

    private NoctoGraphicsConfig() {}

    // --- Проверка спавна частицы (вызывается из ParticleCullingMixin) ---
    public static boolean shouldSpawnParticle(String particleId) {
        if (!particlesEnabled) {
            return false;
        }
        if (particleId != null && !particleId.isEmpty()) {
            String id = particleId.toLowerCase();
            if (DISABLED_PARTICLE_IDS.contains(id)) {
                return false;
            }
            if (!rainSplashParticles && (id.contains("rain") || id.contains("splash") || id.contains("drip"))) {
                return false;
            }
            if (!explosionParticles && (id.contains("explosion") || id.contains("gust") || id.contains("sonic_boom"))) {
                return false;
            }
            if (!waterParticles && (id.contains("bubble") || id.contains("underwater") || id.contains("fishing"))) {
                return false;
            }
            if (!smokeAndFireParticles && (id.contains("smoke") || id.contains("flame") || id.contains("lava") || id.contains("campfire"))) {
                return false;
            }
            if (!potionSwirlParticles && (id.contains("entity_effect") || id.contains("effect") || id.contains("witch"))) {
                return false;
            }
            if (!portalParticles && (id.contains("portal") || id.contains("reverse_portal"))) {
                return false;
            }
            if (!blockBreakParticles && (id.contains("block") || id.contains("dust_pillar") || id.contains("falling_dust"))) {
                return false;
            }
            if (!ambientBiomeParticles && (id.contains("ash") || id.contains("spore") || id.contains("cherry_leaves") || id.contains("pale_oak_leaves"))) {
                return false;
            }
            if (!combatCritParticles && (id.contains("crit") || id.contains("damage_indicator") || id.contains("sweep_attack"))) {
                return false;
            }
        }
        float scale = particleSpawnScale;
        if (scale <= 0.0f) {
            return false;
        }
        if (scale < 1.0f) {
            return ThreadLocalRandom.current().nextFloat() <= scale;
        }
        return true;
    }

    // --- Управление чёрным списком частиц ---
    public static void disableParticle(String particleId) {
        if (particleId != null && !particleId.isBlank()) {
            DISABLED_PARTICLE_IDS.add(particleId.trim().toLowerCase());
        }
    }

    public static void enableParticle(String particleId) {
        if (particleId != null) {
            DISABLED_PARTICLE_IDS.remove(particleId.trim().toLowerCase());
        }
    }

    public static Set<String> disabledParticleIds() {
        return Collections.unmodifiableSet(DISABLED_PARTICLE_IDS);
    }

    // --- Сеттеры ---
    public static void setParticlesEnabled(boolean v) { particlesEnabled = v; }
    public static void setParticleSpawnScale(float v) { particleSpawnScale = Math.clamp(v, 0.0f, 1.0f); }
    public static void setRainSplashParticles(boolean v) { rainSplashParticles = v; }
    public static void setExplosionParticles(boolean v) { explosionParticles = v; }
    public static void setWaterParticles(boolean v) { waterParticles = v; }
    public static void setSmokeAndFireParticles(boolean v) { smokeAndFireParticles = v; }
    public static void setPotionSwirlParticles(boolean v) { potionSwirlParticles = v; }
    public static void setPortalParticles(boolean v) { portalParticles = v; }
    public static void setBlockBreakParticles(boolean v) { blockBreakParticles = v; }
    public static void setAmbientBiomeParticles(boolean v) { ambientBiomeParticles = v; }
    public static void setCombatCritParticles(boolean v) { combatCritParticles = v; }

    public static void setFogEnabled(boolean v) { fogEnabled = v; }
    public static void setFogDistanceMultiplier(float v) { fogDistanceMultiplier = Math.clamp(v, 0.5f, 4.0f); }
    public static void setWaterFogEnabled(boolean v) { waterFogEnabled = v; }
    public static void setLavaFogEnabled(boolean v) { lavaFogEnabled = v; }
    public static void setNetherFogEnabled(boolean v) { netherFogEnabled = v; }
    public static void setBlindnessFogEnabled(boolean v) { blindnessFogEnabled = v; }
    public static void setDarknessFogEnabled(boolean v) { darknessFogEnabled = v; }

    public static void setSkyEnabled(boolean v) { skyEnabled = v; }
    public static void setStarsEnabled(boolean v) { starsEnabled = v; }
    public static void setSunMoonEnabled(boolean v) { sunMoonEnabled = v; }
    public static void setCloudsEnabled(boolean v) { cloudsEnabled = v; }
    public static void setCloudHeight(int v) { cloudHeight = Math.clamp(v, 64, 960); }
    public static void setWeatherEnabled(boolean v) { weatherEnabled = v; }
    public static void setEntityShadowsEnabled(boolean v) { entityShadowsEnabled = v; }
    public static void setBeaconBeamEnabled(boolean v) { beaconBeamEnabled = v; }
    public static void setItemFrameRendering(boolean v) { itemFrameRendering = v; }
    public static void setArmorStandRendering(boolean v) { armorStandRendering = v; }

    public static void setAnimatedTexturesEnabled(boolean v) { animatedTexturesEnabled = v; }
    public static void setChunkFaceCulling(boolean v) { chunkFaceCulling = v; }
    public static void setUseFogOcclusion(boolean v) { useFogOcclusion = v; }
    public static void setEntityDistanceCulling(boolean v) { entityDistanceCulling = v; }
    public static void setMaxEntityRenderDistance(int v) { maxEntityRenderDistance = Math.clamp(v, 16, 512); }
    public static void setShowFpsOverlay(boolean v) { showFpsOverlay = v; }
    public static void setReduceFpsWhenUnfocused(boolean v) { reduceFpsWhenUnfocused = v; }
    public static void setUnfocusedFpsLimit(int v) { unfocusedFpsLimit = Math.clamp(v, 5, 60); }

    // --- Геттеры ---
    public static boolean isParticlesEnabled() { return particlesEnabled; }
    public static float particleSpawnScale() { return particleSpawnScale; }
    public static boolean isRainSplashParticles() { return rainSplashParticles; }
    public static boolean isExplosionParticles() { return explosionParticles; }
    public static boolean isWaterParticles() { return waterParticles; }
    public static boolean isSmokeAndFireParticles() { return smokeAndFireParticles; }
    public static boolean isPotionSwirlParticles() { return potionSwirlParticles; }
    public static boolean isPortalParticles() { return portalParticles; }
    public static boolean isBlockBreakParticles() { return blockBreakParticles; }
    public static boolean isAmbientBiomeParticles() { return ambientBiomeParticles; }
    public static boolean isCombatCritParticles() { return combatCritParticles; }
    public static boolean isFogEnabled() { return fogEnabled; }
    public static float fogDistanceMultiplier() { return fogDistanceMultiplier; }
    public static boolean isWaterFogEnabled() { return waterFogEnabled; }
    public static boolean isLavaFogEnabled() { return lavaFogEnabled; }
    public static boolean isNetherFogEnabled() { return netherFogEnabled; }
    public static boolean isBlindnessFogEnabled() { return blindnessFogEnabled; }
    public static boolean isDarknessFogEnabled() { return darknessFogEnabled; }
    public static boolean isSkyEnabled() { return skyEnabled; }
    public static boolean isStarsEnabled() { return starsEnabled; }
    public static boolean isSunMoonEnabled() { return sunMoonEnabled; }
    public static boolean isCloudsEnabled() { return cloudsEnabled; }
    public static int cloudHeight() { return cloudHeight; }
    public static boolean isWeatherEnabled() { return weatherEnabled; }
    public static boolean isEntityShadowsEnabled() { return entityShadowsEnabled; }
    public static boolean isBeaconBeamEnabled() { return beaconBeamEnabled; }
    public static boolean isItemFrameRendering() { return itemFrameRendering; }
    public static boolean isArmorStandRendering() { return armorStandRendering; }
    public static boolean isAnimatedTexturesEnabled() { return animatedTexturesEnabled; }
    public static boolean isChunkFaceCulling() { return chunkFaceCulling; }
    public static boolean isUseFogOcclusion() { return useFogOcclusion; }
    public static boolean isEntityDistanceCulling() { return entityDistanceCulling; }
    public static int maxEntityRenderDistance() { return maxEntityRenderDistance; }
    public static boolean isShowFpsOverlay() { return showFpsOverlay; }
    public static boolean isReduceFpsWhenUnfocused() { return reduceFpsWhenUnfocused; }
    public static int unfocusedFpsLimit() { return unfocusedFpsLimit; }

    public static DynamicLightMode dynamicLightMode() { return dynamicLightMode; }
    public static void setDynamicLightMode(DynamicLightMode mode) { dynamicLightMode = mode == null ? DynamicLightMode.FANCY : mode; }
    public static int dynamicLightMaxDistance() { return dynamicLightMaxDistance; }
    public static void setDynamicLightMaxDistance(int v) { dynamicLightMaxDistance = Math.clamp(v, 16, 128); }
    public static boolean isDynamicLightWeaponGlow() { return dynamicLightWeaponGlow; }
    public static void setDynamicLightWeaponGlow(boolean v) { dynamicLightWeaponGlow = v; }

    public static int maxRenderDistance() { return maxRenderDistance; }
    public static void setMaxRenderDistance(int v) { maxRenderDistance = Math.clamp(v, 32, 127); }
}
