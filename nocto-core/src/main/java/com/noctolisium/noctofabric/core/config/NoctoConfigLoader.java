package com.noctolisium.noctofabric.core.config;

import com.noctolisium.noctofabric.api.config.AttributeCapConfig;
import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.config.NoctoCoreConfig;
import com.noctolisium.noctofabric.api.config.NoctoIFrameConfig;
import com.noctolisium.noctofabric.api.config.NoctoMovementConfig;
import com.noctolisium.noctofabric.api.config.NoctoParallelConfig;
import com.noctolisium.noctofabric.api.config.NoctoWorldHeightConfig;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.render.FrameGenMode;
import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import com.noctolisium.noctofabric.api.render.NoctoUpscalerConfig;
import com.noctolisium.noctofabric.api.render.RenderBackendMode;
import com.noctolisium.noctofabric.api.render.UpscalerProvider;
import com.noctolisium.noctofabric.api.render.UpscalerQualityPreset;
import com.noctolisium.noctofabric.api.world.NoctoTrackingConfig;
import com.noctolisium.noctofabric.api.world.NoctoWorldProtectionConfig;
import com.noctolisium.noctofabric.api.world.WorldPersistenceMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Загрузчик config/noctofabric.toml без лишних сторонних зависимостей.
 * Поддерживает автогенерацию файла с комментариями, загрузку всех подсистем ядра
 * (combat, attribute_caps, parallel, world_protection, upscaler, storage) и переопределение
 * секретов БД через переменные окружения:
 *   NOCTO_STORAGE_BACKEND, NOCTO_DB_URL, NOCTO_DB_USER, NOCTO_DB_PASSWORD
 */
public final class NoctoConfigLoader {

    public record PostgresSettings(
            String jdbcUrl,
            String username,
            String password,
            String schema,
            int maxPoolSize,
            boolean supabasePoolerMode
    ) {}

    public record LoadedConfig(
            NoctoCoreConfig core,
            String sqliteFileName,
            boolean fallbackToSqliteOnError,
            PostgresSettings postgres
    ) {}

    private static final String DEFAULT_TOML = """
            # Конфигурация ядра NoctoFabric (Minecraft 26.4.x)
            # Секреты БД рекомендуется передавать через переменные окружения:
            #   NOCTO_STORAGE_BACKEND, NOCTO_DB_URL, NOCTO_DB_USER, NOCTO_DB_PASSWORD

            [core]
            enable_rust_native = true
            # По умолчанию включены ванильный урон и ванильная броня, чтобы без балансных правок картоделов/мододелов не было дисбаланса
            enable_core_damage_overhaul = false
            enable_class_skill_trees = true
            enable_gacha_engine = true
            remap_vanilla_damage_types = false
            # Режим системы брони: "vanilla_bridge" (ванильная броня по умолчанию) | "attribute_only" (Endfield: статы + артефакты) | "hybrid"
            defense_mode = "vanilla_bridge"

            [attribute_caps]
            # Снятие ванильных лимитов Minecraft (HP 1024, броня 30, урон 2048) до безопасных RPG-значений
            enabled = true
            max_health = 1000000000.0
            attack_damage = 1000000000.0
            armor = 1000000.0
            armor_toughness = 1000000.0

            [iframes]
            # Кадры неуязвимости (invulnerableTime) по типу урона (0 = не резать комбо/DoT)
            enabled = true
            physical = 10
            heat = 4
            electric = 4
            cryo = 6
            nature = 4
            aether = 4
            true_damage = 0

            [movement]
            # Умный анти-кик сервера (moved too quickly + случайный кик за полёт с крыльями/предметами)
            smart_anti_kick = true
            smart_flight_anti_kick = true
            scan_inventory_for_flight_items = true
            global_bypass = false
            high_speed_threshold = 0.15
            teleport_grace_ticks = 40
            dash_grace_ticks = 25

            [parallel]
            # Многопоточный тик дополнительных измерений (инстанс-арены / активные измерения) по ядрам CPU
            enabled = true
            # По умолчанию true: параллельно тикают только инстанс-арены (безопасные порталы и низкий нагрев CPU)
            instances_only = true
            # 0 = авто (thermal-safe 2..4 воркера для Intel 12-14 Gen и многопоточных CPU)
            worker_threads = 0

            [world_height]
            # Расширение высоты Overworld (строго кратно 16: 384, 512, 1024; макс. min_y + height <= 2032)
            enabled = true
            # Минимальная высота Y (-64 сохраняет совместимость с существующими мирами и уровнем бедрока)
            overworld_min_y = -64
            # Общая высота Overworld (1024 = 64 секции, диапазон Y: -64..959)
            overworld_height = 1024

            [world_protection]
            # Измерения через запятую, для которых запрещена запись в .mca на диск
            # Пример: read_only_dimensions = "minecraft:overworld,noctofabric:hub"
            read_only_dimensions = ""
            # Измерения в режиме Copy-on-Write (временные изменения в RAM с мгновенным откатом)
            copy_on_write_dimensions = ""

            [upscaler]
            # Графический бэкенд: VULKAN_NATIVE | DX12_INTEROP_WINDOWS | OPENGL_COMPAT
            render_backend = "VULKAN_NATIVE"
            # Апскейлер: OFF | DLSS | FSR_1 | FSR_2 | FSR_3 | FSR_4 | XESS | NATIVE_TAA
            provider = "OFF"
            # Пресет: NATIVE_AA | ULTRA_QUALITY | QUALITY | BALANCED | PERFORMANCE | ULTRA_PERFORMANCE | CUSTOM
            quality_preset = "QUALITY"
            # Генерация кадров: OFF | FSR3_FG | DLSS_FG_2X | DLSS_FG_3X | DLSS_FG_4X | XESS_FG
            frame_gen = "OFF"
            custom_render_scale = 0.67
            sharpness = 0.50
            # Мир в масштабе апскейлера, HUD/текст строго в 100% нативном разрешении
            separate_hud_scale = true
            dynamic_resolution = false
            dynamic_target_fps = 120

            [graphics]
            # Встроенный аналог Sodium + Sodium Extra (частицы, туман, детали, FPS в фоне)
            particles_enabled = true
            particle_spawn_scale = 1.0
            rain_splash_particles = true
            explosion_particles = true
            water_particles = true
            smoke_and_fire_particles = true
            potion_swirl_particles = true
            portal_particles = true
            block_break_particles = true
            ambient_biome_particles = true
            combat_crit_particles = true
            # ID частиц через запятую для точечного отключения (например: "minecraft:smoke,minecraft:rain")
            disabled_particles = ""
            fog_enabled = true
            fog_distance_multiplier = 1.0
            clouds_enabled = true
            cloud_height = 192
            entity_shadows = true
            reduce_fps_when_unfocused = true
            unfocused_fps_limit = 15
            show_fps_overlay = false
            max_render_distance = 64

            [hud]
            # Встроенный HUD-виджет отряда из 4 героев (сторонние UI-моды могут отключить его через NoctoHudConfig)
            party_hud_enabled = true
            # Позиция: RIGHT_CENTER, LEFT_CENTER, TOP_RIGHT, TOP_LEFT
            party_hud_anchor = "RIGHT_CENTER"
            party_hud_show_empty = false
            party_hud_show_key_hints = true
            party_hud_offset_x = 0
            party_hud_offset_y = 0

            [tracking]
            # Расширенная дальность трекинга мировых боссов (в чанках; 16 чанков = 256 блоков)
            enabled = true
            default_boss_tracking_chunks = 16
            # Дополнительные EntityType ID боссов через запятую
            world_boss_ids = ""

            [storage]
            # Доступные режимы: "sqlite" (из коробки) или "postgresql" (Supabase / выделенный PostgreSQL)
            backend = "sqlite"
            sqlite_file = "noctofabric.db"
            # Если true и PostgreSQL недоступен при старте — ядро откатится на SQLite вместо остановки
            fallback_to_sqlite_on_error = true

            [storage.postgresql]
            # Формат JDBC: jdbc:postgresql://<host>:<port>/<database>?sslmode=require
            jdbc_url = ""
            username = ""
            password = ""
            schema = "public"
            max_pool_size = 5
            # Обязательно true для Supabase Transaction Pooler (отключает server-side prepared statements)
            supabase_pooler_mode = true
            """;

    public static LoadedConfig loadOrCreate(Path configPath) {
        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (!Files.exists(configPath)) {
                Files.writeString(configPath, DEFAULT_TOML, StandardCharsets.UTF_8);
            }
            Map<String, String> values = parseSimpleToml(Files.readAllLines(configPath, StandardCharsets.UTF_8));
            applySubsystemSettings(values);
            return buildConfig(values);
        } catch (IOException e) {
            System.err.println("[NoctoConfig] Ошибка чтения " + configPath + ", используются настройки по умолчанию: " + e.getMessage());
            return buildConfig(Map.of());
        }
    }

    /**
     * Сохраняет текущие клиентские настройки секций [upscaler] и [graphics] обратно в config/noctofabric.toml,
     * сохраняя все остальные секции ([core], [storage], [parallel], [world_protection], [iframes], [movement], [tracking]).
     */
    public static boolean saveClientVisualSettings(Path configPath) {
        try {
            Path parent = configPath.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (!Files.exists(configPath)) {
                Files.writeString(configPath, DEFAULT_TOML, StandardCharsets.UTF_8);
            }

            List<String> lines = Files.readAllLines(configPath, StandardCharsets.UTF_8);
            StringBuilder out = new StringBuilder();
            String currentSection = "";
            boolean skipSection = false;
            boolean wroteUpscaler = false;
            boolean wroteGraphics = false;
            boolean wroteHud = false;

            for (String line : lines) {
                String trimmed = stripComment(line).trim();
                if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                    currentSection = trimmed.substring(1, trimmed.length() - 1).trim();
                    if ("upscaler".equals(currentSection)) {
                        out.append(renderUpscalerToml()).append('\n');
                        wroteUpscaler = true;
                        skipSection = true;
                        continue;
                    }
                    if ("graphics".equals(currentSection)) {
                        out.append(renderGraphicsToml()).append('\n');
                        wroteGraphics = true;
                        skipSection = true;
                        continue;
                    }
                    if ("hud".equals(currentSection)) {
                        out.append(renderHudToml()).append('\n');
                        wroteHud = true;
                        skipSection = true;
                        continue;
                    }
                    skipSection = false;
                }
                if (!skipSection) {
                    out.append(line).append('\n');
                }
            }
            if (!wroteUpscaler) {
                out.append('\n').append(renderUpscalerToml()).append('\n');
            }
            if (!wroteGraphics) {
                out.append('\n').append(renderGraphicsToml()).append('\n');
            }
            if (!wroteHud) {
                out.append('\n').append(renderHudToml()).append('\n');
            }

            Files.writeString(configPath, out.toString(), StandardCharsets.UTF_8);
            return true;
        } catch (IOException e) {
            System.err.println("[NoctoConfig] Ошибка сохранения " + configPath + ": " + e.getMessage());
            return false;
        }
    }

    private static String renderUpscalerToml() {
        return String.format(
                java.util.Locale.ROOT,
                """
                [upscaler]
                render_backend = "%s"
                provider = "%s"
                quality_preset = "%s"
                frame_gen = "%s"
                custom_render_scale = %.2f
                sharpness = %.2f
                separate_hud_scale = %s
                dynamic_resolution = %s
                dynamic_target_fps = %d
                """,
                NoctoUpscalerConfig.renderBackend().name(),
                NoctoUpscalerConfig.provider().name(),
                NoctoUpscalerConfig.qualityPreset().name(),
                NoctoUpscalerConfig.frameGenMode().name(),
                NoctoUpscalerConfig.effectiveRenderScale(),
                NoctoUpscalerConfig.sharpness(),
                NoctoUpscalerConfig.separateHudScale(),
                NoctoUpscalerConfig.dynamicResolution(),
                NoctoUpscalerConfig.dynamicTargetFps()
        );
    }

    private static String renderGraphicsToml() {
        String disabledCsv = String.join(",", NoctoGraphicsConfig.disabledParticleIds());
        return String.format(
                java.util.Locale.ROOT,
                """
                [graphics]
                particles_enabled = %s
                particle_spawn_scale = %.2f
                rain_splash_particles = %s
                explosion_particles = %s
                water_particles = %s
                smoke_and_fire_particles = %s
                potion_swirl_particles = %s
                portal_particles = %s
                block_break_particles = %s
                ambient_biome_particles = %s
                combat_crit_particles = %s
                disabled_particles = "%s"
                fog_enabled = %s
                fog_distance_multiplier = %.2f
                clouds_enabled = %s
                cloud_height = %d
                entity_shadows = %s
                reduce_fps_when_unfocused = %s
                unfocused_fps_limit = %d
                show_fps_overlay = %s
                max_render_distance = %d
                """,
                NoctoGraphicsConfig.isParticlesEnabled(),
                NoctoGraphicsConfig.particleSpawnScale(),
                NoctoGraphicsConfig.isRainSplashParticles(),
                NoctoGraphicsConfig.isExplosionParticles(),
                NoctoGraphicsConfig.isWaterParticles(),
                NoctoGraphicsConfig.isSmokeAndFireParticles(),
                NoctoGraphicsConfig.isPotionSwirlParticles(),
                NoctoGraphicsConfig.isPortalParticles(),
                NoctoGraphicsConfig.isBlockBreakParticles(),
                NoctoGraphicsConfig.isAmbientBiomeParticles(),
                NoctoGraphicsConfig.isCombatCritParticles(),
                disabledCsv,
                NoctoGraphicsConfig.isFogEnabled(),
                NoctoGraphicsConfig.fogDistanceMultiplier(),
                NoctoGraphicsConfig.isCloudsEnabled(),
                NoctoGraphicsConfig.cloudHeight(),
                NoctoGraphicsConfig.isEntityShadowsEnabled(),
                NoctoGraphicsConfig.isReduceFpsWhenUnfocused(),
                NoctoGraphicsConfig.unfocusedFpsLimit(),
                NoctoGraphicsConfig.isShowFpsOverlay(),
                NoctoGraphicsConfig.maxRenderDistance()
        );
    }

    private static String renderHudToml() {
        return String.format(
                java.util.Locale.ROOT,
                """
                [hud]
                party_hud_enabled = %s
                party_hud_anchor = "%s"
                party_hud_show_empty = %s
                party_hud_show_key_hints = %s
                party_hud_offset_x = %d
                party_hud_offset_y = %d
                """,
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.isPartyHudEnabled(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.partyHudAnchor().name(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.isShowEmptySlots(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.isShowKeyHints(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.offsetX(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.offsetY()
        );
    }

    private static void applySubsystemSettings(Map<String, String> v) {
        // 1. Attribute Caps
        AttributeCapConfig.setEnabled(getBool(v, "attribute_caps.enabled", true));
        AttributeCapConfig.setMax("max_health", getDouble(v, "attribute_caps.max_health", 1_000_000_000.0));
        AttributeCapConfig.setMax("attack_damage", getDouble(v, "attribute_caps.attack_damage", 1_000_000_000.0));
        AttributeCapConfig.setMax("armor", getDouble(v, "attribute_caps.armor", 1_000_000.0));
        AttributeCapConfig.setMax("armor_toughness", getDouble(v, "attribute_caps.armor_toughness", 1_000_000.0));

        // 2. CPU Parallel Engine
        NoctoParallelConfig.setParallelDimensionsEnabled(getBool(v, "parallel.enabled", true));
        NoctoParallelConfig.setParallelInstancesOnly(getBool(v, "parallel.instances_only", true));
        int threads = getInt(v, "parallel.worker_threads", 0);
        if (threads > 0) {
            NoctoParallelConfig.setWorkerThreads(threads);
        }

        // 2b. World Height (1024 по умолчанию для Overworld: Y = -64..959)
        NoctoWorldHeightConfig.setEnabled(getBool(v, "world_height.enabled", true));
        NoctoWorldHeightConfig.configureOverworld(
                getInt(v, "world_height.overworld_min_y", NoctoWorldHeightConfig.DEFAULT_OVERWORLD_MIN_Y),
                getInt(v, "world_height.overworld_height", NoctoWorldHeightConfig.DEFAULT_OVERWORLD_HEIGHT)
        );

        // 3. World Protection (READ_ONLY / COPY_ON_WRITE)
        applyDimensionList(getString(v, "world_protection.read_only_dimensions", ""), WorldPersistenceMode.READ_ONLY);
        applyDimensionList(getString(v, "world_protection.copy_on_write_dimensions", ""), WorldPersistenceMode.COPY_ON_WRITE);

        // 4. Upscaler & Frame Generation
        NoctoUpscalerConfig.setRenderBackend(parseEnum(RenderBackendMode.class, getString(v, "upscaler.render_backend", "VULKAN_NATIVE"), RenderBackendMode.VULKAN_NATIVE));
        UpscalerProvider provider = parseEnum(UpscalerProvider.class, getString(v, "upscaler.provider", "OFF"), UpscalerProvider.OFF);
        UpscalerQualityPreset preset = parseEnum(UpscalerQualityPreset.class, getString(v, "upscaler.quality_preset", "QUALITY"), UpscalerQualityPreset.QUALITY);
        NoctoUpscalerConfig.setUpscaler(provider, preset);
        NoctoUpscalerConfig.setFrameGen(parseEnum(FrameGenMode.class, getString(v, "upscaler.frame_gen", "OFF"), FrameGenMode.OFF));
        NoctoUpscalerConfig.setCustomRenderScale((float) getDouble(v, "upscaler.custom_render_scale", 0.67));
        NoctoUpscalerConfig.setSharpness((float) getDouble(v, "upscaler.sharpness", 0.50));
        NoctoUpscalerConfig.setSeparateHudScale(getBool(v, "upscaler.separate_hud_scale", true));
        NoctoUpscalerConfig.setDynamicResolution(
                getBool(v, "upscaler.dynamic_resolution", false),
                getInt(v, "upscaler.dynamic_target_fps", 120)
        );

        // 5. Per-Damage-Type i-frames
        NoctoIFrameConfig.setEnabled(getBool(v, "iframes.enabled", true));
        NoctoIFrameConfig.setTicks(NoctoDamageType.PHYSICAL, getInt(v, "iframes.physical", 10));
        NoctoIFrameConfig.setTicks(NoctoDamageType.HEAT, getInt(v, "iframes.heat", 4));
        NoctoIFrameConfig.setTicks(NoctoDamageType.ELECTRIC, getInt(v, "iframes.electric", 4));
        NoctoIFrameConfig.setTicks(NoctoDamageType.CRYO, getInt(v, "iframes.cryo", 6));
        NoctoIFrameConfig.setTicks(NoctoDamageType.NATURE, getInt(v, "iframes.nature", 4));
        NoctoIFrameConfig.setTicks(NoctoDamageType.AETHER, getInt(v, "iframes.aether", 4));
        NoctoIFrameConfig.setTicks(NoctoDamageType.TRUE_DAMAGE, getInt(v, "iframes.true_damage", 0));

        // 6. Smart Movement & Flight Anti-Kick
        NoctoMovementConfig.setSmartAntiKickEnabled(getBool(v, "movement.smart_anti_kick", true));
        NoctoMovementConfig.setSmartFlightAntiKickEnabled(getBool(v, "movement.smart_flight_anti_kick", true));
        NoctoMovementConfig.setScanInventoryForFlightItems(getBool(v, "movement.scan_inventory_for_flight_items", true));
        NoctoMovementConfig.setGlobalBypassEnabled(getBool(v, "movement.global_bypass", false));
        NoctoMovementConfig.setHighSpeedBypassThreshold(getDouble(v, "movement.high_speed_threshold", 0.15));
        NoctoMovementConfig.setTeleportGraceTicks(getInt(v, "movement.teleport_grace_ticks", 40));
        NoctoMovementConfig.setDefaultDashGraceTicks(getInt(v, "movement.dash_grace_ticks", 25));

        // 7. Sodium / Sodium Extra-style Client Graphics & Particles
        NoctoGraphicsConfig.setParticlesEnabled(getBool(v, "graphics.particles_enabled", true));
        NoctoGraphicsConfig.setParticleSpawnScale((float) getDouble(v, "graphics.particle_spawn_scale", 1.0));
        NoctoGraphicsConfig.setRainSplashParticles(getBool(v, "graphics.rain_splash_particles", true));
        NoctoGraphicsConfig.setExplosionParticles(getBool(v, "graphics.explosion_particles", true));
        NoctoGraphicsConfig.setWaterParticles(getBool(v, "graphics.water_particles", true));
        NoctoGraphicsConfig.setSmokeAndFireParticles(getBool(v, "graphics.smoke_and_fire_particles", true));
        NoctoGraphicsConfig.setPotionSwirlParticles(getBool(v, "graphics.potion_swirl_particles", true));
        NoctoGraphicsConfig.setPortalParticles(getBool(v, "graphics.portal_particles", true));
        NoctoGraphicsConfig.setBlockBreakParticles(getBool(v, "graphics.block_break_particles", true));
        NoctoGraphicsConfig.setAmbientBiomeParticles(getBool(v, "graphics.ambient_biome_particles", true));
        NoctoGraphicsConfig.setCombatCritParticles(getBool(v, "graphics.combat_crit_particles", true));
        String disabledParticles = getString(v, "graphics.disabled_particles", "");
        if (!disabledParticles.isBlank()) {
            for (String p : disabledParticles.split(",")) {
                NoctoGraphicsConfig.disableParticle(p);
            }
        }
        NoctoGraphicsConfig.setFogEnabled(getBool(v, "graphics.fog_enabled", true));
        NoctoGraphicsConfig.setFogDistanceMultiplier((float) getDouble(v, "graphics.fog_distance_multiplier", 1.0));
        NoctoGraphicsConfig.setCloudsEnabled(getBool(v, "graphics.clouds_enabled", true));
        NoctoGraphicsConfig.setCloudHeight(getInt(v, "graphics.cloud_height", 192));
        NoctoGraphicsConfig.setEntityShadowsEnabled(getBool(v, "graphics.entity_shadows", true));
        NoctoGraphicsConfig.setReduceFpsWhenUnfocused(getBool(v, "graphics.reduce_fps_when_unfocused", true));
        NoctoGraphicsConfig.setUnfocusedFpsLimit(getInt(v, "graphics.unfocused_fps_limit", 15));
        NoctoGraphicsConfig.setShowFpsOverlay(getBool(v, "graphics.show_fps_overlay", false));
        NoctoGraphicsConfig.setMaxRenderDistance(getInt(v, "graphics.max_render_distance", 64));

        // 7.5. Party HUD Widget
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setPartyHudEnabled(getBool(v, "hud.party_hud_enabled", true));
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setPartyHudAnchor(
                parseEnum(com.noctolisium.noctofabric.api.client.NoctoHudConfig.HudAnchor.class,
                        getString(v, "hud.party_hud_anchor", "RIGHT_CENTER"),
                        com.noctolisium.noctofabric.api.client.NoctoHudConfig.HudAnchor.RIGHT_CENTER)
        );
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setShowEmptySlots(getBool(v, "hud.party_hud_show_empty", false));
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setShowKeyHints(getBool(v, "hud.party_hud_show_key_hints", true));
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setOffsetX(getInt(v, "hud.party_hud_offset_x", 0));
        com.noctolisium.noctofabric.api.client.NoctoHudConfig.setOffsetY(getInt(v, "hud.party_hud_offset_y", 0));

        // 8. Boss & Entity Tracking Range
        NoctoTrackingConfig.setEnabled(getBool(v, "tracking.enabled", true));
        NoctoTrackingConfig.setDefaultBossTrackingChunks(getInt(v, "tracking.default_boss_tracking_chunks", 16));
        String bossIds = getString(v, "tracking.world_boss_ids", "");
        if (!bossIds.isBlank()) {
            for (String b : bossIds.split(",")) {
                NoctoTrackingConfig.markAsWorldBoss(b);
            }
        }
    }

    private static void applyDimensionList(String csv, WorldPersistenceMode mode) {
        if (csv == null || csv.isBlank()) {
            return;
        }
        for (String part : csv.split(",")) {
            String dim = part.trim();
            if (!dim.isEmpty()) {
                NoctoWorldProtectionConfig.setMode(dim, mode);
            }
        }
    }

    private static LoadedConfig buildConfig(Map<String, String> v) {
        boolean enableRust = getBool(v, "core.enable_rust_native", true);
        boolean enableDamage = getBool(v, "core.enable_core_damage_overhaul", false);
        boolean enableSkills = getBool(v, "core.enable_class_skill_trees", true);
        boolean enableGacha = getBool(v, "core.enable_gacha_engine", true);
        boolean remapVanilla = getBool(v, "core.remap_vanilla_damage_types", false);
        DefenseMode defenseMode = DefenseMode.parse(getString(v, "core.defense_mode", "vanilla_bridge"));

        String backend = envOr("NOCTO_STORAGE_BACKEND", getString(v, "storage.backend", "sqlite"))
                .trim()
                .toLowerCase();
        String sqliteFile = getString(v, "storage.sqlite_file", "noctofabric.db");
        boolean fallbackSqlite = getBool(v, "storage.fallback_to_sqlite_on_error", true);

        String jdbcUrl = envOr("NOCTO_DB_URL", getString(v, "storage.postgresql.jdbc_url", ""));
        String dbUser = envOr("NOCTO_DB_USER", getString(v, "storage.postgresql.username", ""));
        String dbPass = envOr("NOCTO_DB_PASSWORD", getString(v, "storage.postgresql.password", ""));
        String schema = getString(v, "storage.postgresql.schema", "public");
        int maxPool = Math.clamp(getInt(v, "storage.postgresql.max_pool_size", 5), 1, 32);
        boolean poolerMode = getBool(v, "storage.postgresql.supabase_pooler_mode", true);

        NoctoCoreConfig core = new NoctoCoreConfig(
                enableRust,
                enableDamage,
                enableSkills,
                enableGacha,
                remapVanilla,
                defenseMode,
                backend
        );

        PostgresSettings pg = new PostgresSettings(jdbcUrl, dbUser, dbPass, schema, maxPool, poolerMode);
        return new LoadedConfig(core, sqliteFile, fallbackSqlite, pg);
    }

    private static Map<String, String> parseSimpleToml(List<String> lines) {
        Map<String, String> map = new HashMap<>();
        String currentSection = "";

        for (String rawLine : lines) {
            String line = stripComment(rawLine).trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("[") && line.endsWith("]")) {
                currentSection = line.substring(1, line.length() - 1).trim();
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq).trim();
            String val = unquote(line.substring(eq + 1).trim());
            String fullKey = currentSection.isEmpty() ? key : currentSection + "." + key;
            map.put(fullKey, val);
        }
        return map;
    }

    private static String stripComment(String line) {
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"' && (i == 0 || line.charAt(i - 1) != '\\')) {
                inQuotes = !inQuotes;
            } else if (c == '#' && !inQuotes) {
                return line.substring(0, i);
            }
        }
        return line;
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static String envOr(String envKey, String fallback) {
        String env = System.getenv(envKey);
        return (env != null && !env.isBlank()) ? env : fallback;
    }

    private static String getString(Map<String, String> m, String key, String def) {
        return m.getOrDefault(key, def);
    }

    private static boolean getBool(Map<String, String> m, String key, boolean def) {
        String v = m.get(key);
        return v == null ? def : Boolean.parseBoolean(v);
    }

    private static int getInt(Map<String, String> m, String key, int def) {
        String v = m.get(key);
        if (v == null) {
            return def;
        }
        try {
            return Integer.parseInt(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static double getDouble(Map<String, String> m, String key, double def) {
        String v = m.get(key);
        if (v == null) {
            return def;
        }
        try {
            return Double.parseDouble(v);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw, E fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }
}
