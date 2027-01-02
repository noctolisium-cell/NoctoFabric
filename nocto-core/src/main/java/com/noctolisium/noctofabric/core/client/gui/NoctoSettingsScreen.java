package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.render.FrameGenMode;
import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import com.noctolisium.noctofabric.api.render.NoctoUpscalerConfig;
import com.noctolisium.noctofabric.api.render.RenderBackendMode;
import com.noctolisium.noctofabric.api.render.UpscalerProvider;
import com.noctolisium.noctofabric.api.render.UpscalerQualityPreset;
import com.noctolisium.noctofabric.core.client.render.NoctoUpscalerRuntime;
import com.noctolisium.noctofabric.core.config.NoctoConfigLoader;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.nio.file.Path;
import java.util.Locale;

/**
 * Встроенный клиентский экран настроек NoctoFabric (Minecraft 26.4.1) в стиле Sodium / Sodium Extra:
 *  - Вкладка 0: Апскейлер (DLSS / FSR 1-4 / XeSS / Frame Gen / Vulkan & DX12 Interop / HUD 100%)
 *  - Вкладка 1: Частицы (общий тумблер, плотность 0..100%, 9 категорий частиц)
 *  - Вкладка 2: Графика и Туман (туман, облака и высота до 384, небо, тени, FPS в фоне, FPS-оверлей)
 *
 * Открывается командой /noctoui или из кода: NoctoSettingsScreen.open(parentScreen).
 */
public final class NoctoSettingsScreen extends Screen {
    private static final int TAB_UPSCALER = 0;
    private static final int TAB_PARTICLES = 1;
    private static final int TAB_GRAPHICS = 2;

    private static final int BG_DIM = 0xB80A0F14;
    private static final int PANEL_BG = 0xE6111821;
    private static final int PANEL_BORDER = 0xFF283A4E;
    private static final int ACCENT = 0xFF38BDF8;
    private static final int TEXT_MAIN = 0xFFE2E8F0;
    private static final int TEXT_SUB = 0xFF94A3B8;
    private static final int TEXT_OK = 0xFF4ADE80;

    private final Screen parent;
    private int activeTab = TAB_UPSCALER;
    private String statusBanner = "";

    private static volatile boolean vanillaVideoBypassOnce = false;

    public static boolean consumeVanillaVideoBypass() {
        if (vanillaVideoBypassOnce) {
            vanillaVideoBypassOnce = false;
            return true;
        }
        return false;
    }

    public static void openVanillaVideoSettings(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            vanillaVideoBypassOnce = true;
            mc.setScreenAndShow(new net.minecraft.client.gui.screens.options.VideoSettingsScreen(parent, mc, mc.options));
        }
    }

    public NoctoSettingsScreen(Screen parent) {
        super(Component.literal("Настройки графики NoctoFabric"));
        this.parent = parent;
    }

    public static void open(Screen parent) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null) {
            mc.setScreenAndShow(new NoctoSettingsScreen(parent));
        }
    }

    @Override
    protected void init() {
        clearWidgets();

        int panelW = Math.min(480, this.width - 24);
        int panelX = (this.width - panelW) / 2;
        int tabY = 28;
        int tabW = (panelW - 12) / 3;

        addRenderableWidget(Button.builder(
                Component.literal(activeTab == TAB_UPSCALER ? "▸ Апскейлер / FG" : "Апскейлер / FG"),
                b -> switchTab(TAB_UPSCALER)
        ).bounds(panelX, tabY, tabW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(activeTab == TAB_PARTICLES ? "▸ Частицы" : "Частицы"),
                b -> switchTab(TAB_PARTICLES)
        ).bounds(panelX + tabW + 6, tabY, tabW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal(activeTab == TAB_GRAPHICS ? "▸ Графика / Туман" : "Графика / Туман"),
                b -> switchTab(TAB_GRAPHICS)
        ).bounds(panelX + (tabW + 6) * 2, tabY, tabW, 20).build());

        int contentY = tabY + 34;
        int colGap = 8;
        int colW = (panelW - colGap) / 2;
        int leftX = panelX;
        int rightX = panelX + colW + colGap;

        switch (activeTab) {
            case TAB_UPSCALER -> buildUpscalerTab(leftX, rightX, contentY, colW);
            case TAB_PARTICLES -> buildParticlesTab(leftX, rightX, contentY, colW);
            case TAB_GRAPHICS -> buildGraphicsTab(leftX, rightX, contentY, colW);
            default -> {}
        }

        // Нижняя панель действий (4 кнопки: Сохранить, Клавиатура 100%, Ванильная графика, Закрыть)
        int footerY = this.height - 30;
        int btnW = (panelW - 18) / 4;

        addRenderableWidget(Button.builder(
                Component.literal("Сохранить"),
                b -> {
                    Path cfgPath = FabricLoader.getInstance().getConfigDir().resolve("noctofabric.toml");
                    boolean ok = NoctoConfigLoader.saveClientVisualSettings(cfgPath);
                    this.statusBanner = ok ? "Сохранено в config/noctofabric.toml" : "Ошибка сохранения конфига!";
                }
        ).bounds(panelX, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Клавиатура"),
                b -> NoctoKeyboardScreen.open(this)
        ).bounds(panelX + (btnW + 6), footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Моды..."),
                b -> NoctoModsScreen.open(this)
        ).bounds(panelX + (btnW + 6) * 2, footerY, btnW, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Закрыть"),
                b -> onClose()
        ).bounds(panelX + (btnW + 6) * 3, footerY, btnW, 20).build());
    }

    private void buildUpscalerTab(int lx, int rx, int y, int w) {
        int step = 24;

        addRenderableWidget(Button.builder(
                Component.literal("Бэкенд: " + NoctoUpscalerConfig.renderBackend().name()),
                b -> {
                    NoctoUpscalerConfig.setRenderBackend(nextEnum(NoctoUpscalerConfig.renderBackend(), RenderBackendMode.values()));
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Апскейлер: " + NoctoUpscalerConfig.provider().name()),
                b -> {
                    NoctoUpscalerConfig.setUpscaler(
                            nextEnum(NoctoUpscalerConfig.provider(), UpscalerProvider.values()),
                            NoctoUpscalerConfig.qualityPreset()
                    );
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addRenderableWidget(Button.builder(
                Component.literal("Пресет: " + NoctoUpscalerConfig.qualityPreset().name()),
                b -> {
                    NoctoUpscalerConfig.setUpscaler(
                            NoctoUpscalerConfig.provider(),
                            nextEnum(NoctoUpscalerConfig.qualityPreset(), UpscalerQualityPreset.values())
                    );
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Frame Gen: " + NoctoUpscalerConfig.frameGenMode().name()),
                b -> {
                    NoctoUpscalerConfig.setFrameGen(nextEnum(NoctoUpscalerConfig.frameGenMode(), FrameGenMode.values()));
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addRenderableWidget(Button.builder(
                Component.literal(String.format(Locale.ROOT, "Резкость: %d%%", Math.round(NoctoUpscalerConfig.sharpness() * 100))),
                b -> {
                    float next = NoctoUpscalerConfig.sharpness() + 0.25f;
                    if (next > 1.01f) next = 0.0f;
                    NoctoUpscalerConfig.setSharpness(next);
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("HUD 100% натив: " + onOff(NoctoUpscalerConfig.separateHudScale())),
                b -> {
                    NoctoUpscalerConfig.setSeparateHudScale(!NoctoUpscalerConfig.separateHudScale());
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addRenderableWidget(Button.builder(
                Component.literal("Динам. разрешение: " + onOff(NoctoUpscalerConfig.dynamicResolution())),
                b -> {
                    NoctoUpscalerConfig.setDynamicResolution(!NoctoUpscalerConfig.dynamicResolution(), NoctoUpscalerConfig.dynamicTargetFps());
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Целевой FPS: " + NoctoUpscalerConfig.dynamicTargetFps()),
                b -> {
                    int[] fpsOptions = {60, 90, 120, 144, 165, 240};
                    int cur = NoctoUpscalerConfig.dynamicTargetFps();
                    int next = fpsOptions[0];
                    for (int i = 0; i < fpsOptions.length; i++) {
                        if (fpsOptions[i] == cur) {
                            next = fpsOptions[(i + 1) % fpsOptions.length];
                            break;
                        }
                    }
                    NoctoUpscalerConfig.setDynamicResolution(NoctoUpscalerConfig.dynamicResolution(), next);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());
    }

    private void buildParticlesTab(int lx, int rx, int y, int w) {
        int step = 24;

        addToggle(lx, y, w, "Все частицы", NoctoGraphicsConfig.isParticlesEnabled(), NoctoGraphicsConfig::setParticlesEnabled);
        addRenderableWidget(Button.builder(
                Component.literal(String.format(Locale.ROOT, "Плотность: %d%%", Math.round(NoctoGraphicsConfig.particleSpawnScale() * 100))),
                b -> {
                    float next = NoctoGraphicsConfig.particleSpawnScale() + 0.25f;
                    if (next > 1.01f) next = 0.0f;
                    NoctoGraphicsConfig.setParticleSpawnScale(next);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addToggle(lx, y, w, "Дождь и брызги", NoctoGraphicsConfig.isRainSplashParticles(), NoctoGraphicsConfig::setRainSplashParticles);
        addToggle(rx, y, w, "Взрывы", NoctoGraphicsConfig.isExplosionParticles(), NoctoGraphicsConfig::setExplosionParticles);

        y += step;
        addToggle(lx, y, w, "Вода и пузыри", NoctoGraphicsConfig.isWaterParticles(), NoctoGraphicsConfig::setWaterParticles);
        addToggle(rx, y, w, "Дым и огонь", NoctoGraphicsConfig.isSmokeAndFireParticles(), NoctoGraphicsConfig::setSmokeAndFireParticles);

        y += step;
        addToggle(lx, y, w, "Эффекты зелий", NoctoGraphicsConfig.isPotionSwirlParticles(), NoctoGraphicsConfig::setPotionSwirlParticles);
        addToggle(rx, y, w, "Порталы", NoctoGraphicsConfig.isPortalParticles(), NoctoGraphicsConfig::setPortalParticles);

        y += step;
        addToggle(lx, y, w, "Ломание блоков", NoctoGraphicsConfig.isBlockBreakParticles(), NoctoGraphicsConfig::setBlockBreakParticles);
        addToggle(rx, y, w, "Биомные частицы", NoctoGraphicsConfig.isAmbientBiomeParticles(), NoctoGraphicsConfig::setAmbientBiomeParticles);

        y += step;
        addToggle(lx, y, w, "Боевые криты", NoctoGraphicsConfig.isCombatCritParticles(), NoctoGraphicsConfig::setCombatCritParticles);
    }

    private void buildGraphicsTab(int lx, int rx, int y, int w) {
        int step = 22;

        Minecraft mc = Minecraft.getInstance();
        int currentRd = (mc != null && mc.options != null) ? mc.options.renderDistance().get() : 16;
        addRenderableWidget(Button.builder(
                Component.literal("Прогрузка: " + currentRd + " чанков"),
                b -> {
                    int[] presets = {16, 24, 32, 48, 64, 96, 127};
                    int next = presets[0];
                    for (int i = 0; i < presets.length; i++) {
                        if (currentRd < presets[i]) {
                            next = presets[i];
                            break;
                        }
                    }
                    if (next > NoctoGraphicsConfig.maxRenderDistance()) {
                        NoctoGraphicsConfig.setMaxRenderDistance(next);
                    }
                    if (mc != null && mc.options != null) {
                        mc.options.renderDistance().set(next);
                        mc.options.save();
                    }
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addRenderableWidget(Button.builder(
                Component.literal("Лимит прогрузки: " + NoctoGraphicsConfig.maxRenderDistance()),
                b -> {
                    int[] caps = {32, 48, 64, 96, 127};
                    int curCap = NoctoGraphicsConfig.maxRenderDistance();
                    int nextCap = caps[0];
                    for (int i = 0; i < caps.length; i++) {
                        if (caps[i] == curCap) {
                            nextCap = caps[(i + 1) % caps.length];
                            break;
                        }
                    }
                    NoctoGraphicsConfig.setMaxRenderDistance(nextCap);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addToggle(lx, y, w, "Туман", NoctoGraphicsConfig.isFogEnabled(), NoctoGraphicsConfig::setFogEnabled);
        addRenderableWidget(Button.builder(
                Component.literal(String.format(Locale.ROOT, "Дальность тумана: %.1fx", NoctoGraphicsConfig.fogDistanceMultiplier())),
                b -> {
                    float[] mults = {0.5f, 1.0f, 1.5f, 2.0f, 3.0f};
                    float cur = NoctoGraphicsConfig.fogDistanceMultiplier();
                    float next = mults[0];
                    for (int i = 0; i < mults.length; i++) {
                        if (Math.abs(mults[i] - cur) < 0.05f) {
                            next = mults[(i + 1) % mults.length];
                            break;
                        }
                    }
                    NoctoGraphicsConfig.setFogDistanceMultiplier(next);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addToggle(lx, y, w, "Облака", NoctoGraphicsConfig.isCloudsEnabled(), NoctoGraphicsConfig::setCloudsEnabled);
        addRenderableWidget(Button.builder(
                Component.literal("Высота облаков: " + NoctoGraphicsConfig.cloudHeight()),
                b -> {
                    int[] heights = {128, 192, 256, 320, 384, 512, 768, 960};
                    int cur = NoctoGraphicsConfig.cloudHeight();
                    int next = heights[0];
                    for (int i = 0; i < heights.length; i++) {
                        if (heights[i] == cur) {
                            next = heights[(i + 1) % heights.length];
                            break;
                        }
                    }
                    NoctoGraphicsConfig.setCloudHeight(next);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addToggle(lx, y, w, "Небо", NoctoGraphicsConfig.isSkyEnabled(), NoctoGraphicsConfig::setSkyEnabled);
        addToggle(rx, y, w, "Погода", NoctoGraphicsConfig.isWeatherEnabled(), NoctoGraphicsConfig::setWeatherEnabled);

        y += step;
        addRenderableWidget(Button.builder(
                Component.literal("Динам. свет: " + NoctoGraphicsConfig.dynamicLightMode().displayName()),
                b -> {
                    NoctoGraphicsConfig.setDynamicLightMode(NoctoGraphicsConfig.dynamicLightMode().next());
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());
        addToggle(rx, y, w, "Свечение стих. оружия", NoctoGraphicsConfig.isDynamicLightWeaponGlow(), NoctoGraphicsConfig::setDynamicLightWeaponGlow);

        y += step;
        addToggle(lx, y, w, "Тени сущностей", NoctoGraphicsConfig.isEntityShadowsEnabled(), NoctoGraphicsConfig::setEntityShadowsEnabled);
        addToggle(rx, y, w, "Лучи маяков", NoctoGraphicsConfig.isBeaconBeamEnabled(), NoctoGraphicsConfig::setBeaconBeamEnabled);

        y += step;
        addToggle(lx, y, w, "Снижать FPS в фоне", NoctoGraphicsConfig.isReduceFpsWhenUnfocused(), NoctoGraphicsConfig::setReduceFpsWhenUnfocused);
        addRenderableWidget(Button.builder(
                Component.literal("Лимит FPS в фоне: " + NoctoGraphicsConfig.unfocusedFpsLimit()),
                b -> {
                    int[] limits = {10, 15, 20, 30};
                    int cur = NoctoGraphicsConfig.unfocusedFpsLimit();
                    int next = limits[0];
                    for (int i = 0; i < limits.length; i++) {
                        if (limits[i] == cur) {
                            next = limits[(i + 1) % limits.length];
                            break;
                        }
                    }
                    NoctoGraphicsConfig.setUnfocusedFpsLimit(next);
                    rebuild();
                }
        ).bounds(rx, y, w, 20).build());

        y += step;
        addToggle(lx, y, w, "FPS-оверлей", NoctoGraphicsConfig.isShowFpsOverlay(), NoctoGraphicsConfig::setShowFpsOverlay);
        addToggle(rx, y, w, "HUD отряда (4 героя)",
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.isPartyHudEnabled(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig::setPartyHudEnabled);

        y += step;
        addRenderableWidget(Button.builder(
                Component.literal("Позиция HUD: " + com.noctolisium.noctofabric.api.client.NoctoHudConfig.partyHudAnchor().name()),
                b -> {
                    var next = nextEnum(
                            com.noctolisium.noctofabric.api.client.NoctoHudConfig.partyHudAnchor(),
                            com.noctolisium.noctofabric.api.client.NoctoHudConfig.HudAnchor.values()
                    );
                    com.noctolisium.noctofabric.api.client.NoctoHudConfig.setPartyHudAnchor(next);
                    rebuild();
                }
        ).bounds(lx, y, w, 20).build());

        addToggle(rx, y, w, "Подсказки клавиш HUD",
                com.noctolisium.noctofabric.api.client.NoctoHudConfig.isShowKeyHints(),
                com.noctolisium.noctofabric.api.client.NoctoHudConfig::setShowKeyHints);

        y += step;
        addToggle(lx, y, w, "Катсцена загрузки",
                com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry.isGloballyEnabled(),
                com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry::setGloballyEnabled);
        addRenderableWidget(Button.builder(
                Component.literal("Предпросмотр катсцены"),
                b -> com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine.playPreview(this)
        ).bounds(rx, y, w, 20).build());
    }

    private void addToggle(int x, int y, int w, String label, boolean current, java.util.function.Consumer<Boolean> setter) {
        addRenderableWidget(Button.builder(
                Component.literal(label + ": " + onOff(current)),
                b -> {
                    setter.accept(!current);
                    rebuild();
                }
        ).bounds(x, y, w, 20).build());
    }

    private void switchTab(int tab) {
        this.activeTab = tab;
        this.statusBanner = "";
        rebuild();
    }

    private void rebuild() {
        this.init();
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        g.fill(0, 0, this.width, this.height, BG_DIM);

        int panelW = Math.min(476, this.width - 12);
        int panelX = (this.width - panelW) / 2;
        int panelTop = 8;
        int panelBottom = this.height - 8;

        g.fill(panelX - 1, panelTop - 1, panelX + panelW + 1, panelBottom + 1, PANEL_BORDER);
        g.fill(panelX, panelTop, panelX + panelW, panelBottom, PANEL_BG);

        String titleText = "NoctoFabric Core — Настройки графики и апскейлера";
        g.text(this.font, Component.literal(titleText), (this.width - this.font.width(titleText)) / 2, 14, ACCENT, false);

        if (activeTab == TAB_UPSCALER) {
            String hwInfo = NoctoUpscalerRuntime.activeSummary();
            g.text(this.font, Component.literal(hwInfo), panelX + 10, this.height - 46, TEXT_SUB, false);
        }

        if (statusBanner != null && !statusBanner.isEmpty()) {
            g.text(this.font, Component.literal(statusBanner), (this.width - this.font.width(statusBanner)) / 2, this.height - 46, TEXT_OK, false);
        }

        super.extractRenderState(g);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.parent);
        }
    }

    private static String onOff(boolean v) {
        return v ? "ВКЛ" : "ВЫКЛ";
    }

    private static <E extends Enum<E>> E nextEnum(E current, E[] values) {
        return values[(current.ordinal() + 1) % values.length];
    }
}
