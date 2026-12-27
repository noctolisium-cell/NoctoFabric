package com.noctolisium.noctofabric.core.client.cutscene;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.noctolisium.noctofabric.api.cutscene.CutsceneSlide;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneRenderContext;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneSpec;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneTrigger;
import com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry;
import com.noctolisium.noctofabric.api.cutscene.ProgressBarStyle;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.client.gui.NoctoCutsceneScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Движок полностью настраиваемых загрузочных катсцен NoctoFabric:
 * - Читает конфиг config/noctofabric_loading_cutscene.json (автоматически создаёт шаблон при первом запуске).
 * - Поддерживает регистрацию из любых контент-модов через NoctoLoadingCutsceneRegistry и NoctoBuilders.loadingCutscene().
 * - Рендерит статичные арты с Ken Burns (зум/панорама), покадровые анимации (frameTextures + fps),
 *   кинематографичные чёрные полосы (letterbox), субтитры с печатной машинкой, советы и полосу прогресса.
 * - Позволяет контент-модам подменить рендер целиком через LoadingCutsceneRenderer (шейдеры, видеоплеер, 3D).
 */
public final class NoctoLoadingCutsceneEngine {
    public static final String CONFIG_FILENAME = "noctofabric_loading_cutscene.json";
    private static final String DEFAULT_ID = "noctofabric:default";
    private static final String USER_CONFIG_ID = "noctofabric:user_config";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static volatile long sessionStartMs = 0L;
    private static volatile String lastSessionKey = "";
    private static volatile boolean initialized = false;

    // Кэш рефлексии для blit текстур в MC 26.4.1
    private static volatile boolean blitLookupDone = false;
    private static volatile Method blitMethod = null;
    private static volatile Object guiTexturedPipeline = null;

    private NoctoLoadingCutsceneEngine() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        // По умолчанию ядро НЕ регистрирует свою катсцену — запуск и загрузка остаются 100% ванильными,
        // пока контент-мод (через NoctoBuilders.loadingCutscene) или пользователь (enabled: true в JSON) не задаст свою.
        reloadFromConfig();
    }

    private static LoadingCutsceneSpec createDemoPreviewSpec() {
        List<CutsceneSlide> demoSlides = List.of(
                new CutsceneSlide(
                        4500L, 700L, "", List.of(), 24f,
                        "NOCTOFABRIC CUTSCENE API",
                        "Демо-предпросмотр: по умолчанию экраны загрузки остаются ванильными.",
                        "Подключи свой мод через NoctoBuilders.loadingCutscene() или включи enabled: true в config/noctofabric_loading_cutscene.json",
                        44f, 1.0f, 1.06f, 0f, 0f
                ),
                new CutsceneSlide(
                        4500L, 700L, "", List.of(), 24f,
                        "ОТ СТАРТА ИГРЫ ДО ДАНЖЕЙ",
                        "Поддерживаются GAME_STARTUP, RESOURCE_RELOAD, WORLD_JOIN и DIMENSION_CHANGE.",
                        "/noctocutscene reload — горячая перезагрузка JSON-конфига без перезапуска игры.",
                        44f, 1.0f, 1.06f, 0f, 0f
                )
        );
        return new LoadingCutsceneSpec(
                DEFAULT_ID,
                true,
                0,
                EnumSet.of(LoadingCutsceneTrigger.STORY_EVENT),
                "*",
                demoSlides,
                0xFF070B12,
                0xFF101B2D,
                0xFF38BDF8,
                0.10f,
                ProgressBarStyle.BOTTOM_LINE,
                true,
                "ESC — пропустить",
                0L,
                "",
                true
        );
    }

    /**
     * Загружает (или создаёт шаблон) config/noctofabric_loading_cutscene.json.
     * Возвращает true, если пользовательский JSON успешно применён.
     */
    public static boolean reloadFromConfig() {
        try {
            Path cfgDir = FabricLoader.getInstance().getConfigDir();
            Files.createDirectories(cfgDir);
            Path cfgFile = cfgDir.resolve(CONFIG_FILENAME);

            if (!Files.exists(cfgFile)) {
                writeDefaultTemplate(cfgFile);
                return false;
            }

            String raw = Files.readString(cfgFile, StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(raw).getAsJsonObject();

            if (root.has("globallyEnabled")) {
                NoctoLoadingCutsceneRegistry.setGloballyEnabled(root.get("globallyEnabled").getAsBoolean());
            }

            boolean enabled = root.has("enabled") && root.get("enabled").getAsBoolean();
            if (!enabled) {
                NoctoLoadingCutsceneRegistry.unregister(USER_CONFIG_ID);
                return false;
            }
            int priority = root.has("priority") ? root.get("priority").getAsInt() : 100;
            String dimFilter = getStr(root, "dimensionFilter", "*");
            int bgTop = parseColor(getStr(root, "backgroundColor", "#FF070B12"), 0xFF070B12);
            int bgBot = parseColor(getStr(root, "gradientBottomColor", "#FF101B2D"), 0xFF101B2D);
            int accent = parseColor(getStr(root, "accentColor", "#FF38BDF8"), 0xFF38BDF8);
            float letterbox = root.has("letterboxRatio") ? root.get("letterboxRatio").getAsFloat() : 0.10f;
            ProgressBarStyle barStyle = parseProgressStyle(getStr(root, "progressBarStyle", "BOTTOM_LINE"));
            boolean skippable = !root.has("skippable") || root.get("skippable").getAsBoolean();
            String skipHint = getStr(root, "skipHint", "ESC — пропустить");
            long minDurationMs = root.has("minDurationMs") ? root.get("minDurationMs").getAsLong() : 0L;
            String soundId = getStr(root, "soundEventId", "");
            boolean loop = !root.has("loop") || root.get("loop").getAsBoolean();

            Set<LoadingCutsceneTrigger> triggers = EnumSet.noneOf(LoadingCutsceneTrigger.class);
            if (root.has("triggers") && root.get("triggers").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("triggers")) {
                    try {
                        triggers.add(LoadingCutsceneTrigger.valueOf(el.getAsString().trim().toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
            if (triggers.isEmpty()) {
                triggers.add(LoadingCutsceneTrigger.WORLD_JOIN);
                triggers.add(LoadingCutsceneTrigger.DIMENSION_CHANGE);
                triggers.add(LoadingCutsceneTrigger.STORY_EVENT);
            }

            List<CutsceneSlide> slides = new ArrayList<>();
            if (root.has("slides") && root.get("slides").isJsonArray()) {
                for (JsonElement el : root.getAsJsonArray("slides")) {
                    if (!el.isJsonObject()) continue;
                    JsonObject s = el.getAsJsonObject();
                    List<String> frames = new ArrayList<>();
                    if (s.has("frameTextures") && s.get("frameTextures").isJsonArray()) {
                        for (JsonElement f : s.getAsJsonArray("frameTextures")) {
                            String v = f.getAsString().trim();
                            if (!v.isEmpty()) frames.add(v);
                        }
                    }
                    slides.add(new CutsceneSlide(
                            s.has("durationMs") ? s.get("durationMs").getAsLong() : 4500L,
                            s.has("fadeMs") ? s.get("fadeMs").getAsLong() : 600L,
                            getStr(s, "textureId", ""),
                            frames,
                            s.has("fps") ? s.get("fps").getAsFloat() : 24f,
                            getStr(s, "title", ""),
                            getStr(s, "subtitle", ""),
                            getStr(s, "tip", ""),
                            s.has("typewriterCharsPerSec") ? s.get("typewriterCharsPerSec").getAsFloat() : 42f,
                            s.has("zoomStart") ? s.get("zoomStart").getAsFloat() : 1.0f,
                            s.has("zoomEnd") ? s.get("zoomEnd").getAsFloat() : 1.06f,
                            s.has("panX") ? s.get("panX").getAsFloat() : 0f,
                            s.has("panY") ? s.get("panY").getAsFloat() : 0f
                    ));
                }
            }

            if (!slides.isEmpty()) {
                NoctoLoadingCutsceneRegistry.register(new LoadingCutsceneSpec(
                        USER_CONFIG_ID,
                        enabled,
                        priority,
                        triggers,
                        dimFilter,
                        slides,
                        bgTop,
                        bgBot,
                        accent,
                        letterbox,
                        barStyle,
                        skippable,
                        skipHint,
                        minDurationMs,
                        soundId,
                        loop
                ));
                return true;
            }
            return false;
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.warn("[NoctoCutscene] Ошибка чтения {}: {}", CONFIG_FILENAME, e.getMessage());
            return false;
        }
    }

    public static void resetSession() {
        sessionStartMs = System.currentTimeMillis();
    }

    public static void playPreview(Screen parent) {
        init();
        Optional<NoctoLoadingCutsceneRegistry.RegisteredCutscene> resolved =
                NoctoLoadingCutsceneRegistry.resolve(LoadingCutsceneTrigger.STORY_EVENT, "*");
        if (resolved.isEmpty()) {
            resolved = NoctoLoadingCutsceneRegistry.resolve(LoadingCutsceneTrigger.GAME_STARTUP, "*");
        }
        if (resolved.isEmpty()) {
            resolved = NoctoLoadingCutsceneRegistry.resolve(LoadingCutsceneTrigger.WORLD_JOIN, "*");
        }
        if (resolved.isPresent()) {
            NoctoCutsceneScreen.play(resolved.get().spec(), resolved.get().customRenderer(), parent, null);
        } else {
            NoctoCutsceneScreen.play(createDemoPreviewSpec(), null, parent, null);
        }
    }

    /**
     * Вызывается из LoadingCutsceneScreenMixin поверх LevelLoadingScreen.
     */
    public static void renderLoadingOverlay(
            GuiGraphicsExtractor g,
            LoadingCutsceneTrigger trigger,
            String dimensionId,
            float progress
    ) {
        init();
        Optional<NoctoLoadingCutsceneRegistry.RegisteredCutscene> opt =
                NoctoLoadingCutsceneRegistry.resolve(trigger, dimensionId);
        if (opt.isEmpty()) {
            return;
        }
        NoctoLoadingCutsceneRegistry.RegisteredCutscene reg = opt.get();
        String key = reg.spec().id() + "|" + trigger.name() + "|" + (dimensionId == null ? "*" : dimensionId);
        long now = System.currentTimeMillis();
        if (!key.equals(lastSessionKey) || sessionStartMs == 0L || (now - sessionStartMs) > 120_000L) {
            lastSessionKey = key;
            sessionStartMs = now;
        }
        long elapsed = Math.max(0L, now - sessionStartMs);
        renderCutsceneFrame(g, reg.spec(), reg.customRenderer(), elapsed, progress, false);
    }

    /**
     * Основной конвейер отрисовки одного кадра загрузочной катсцены.
     */
    public static void renderCutsceneFrame(
            GuiGraphicsExtractor g,
            LoadingCutsceneSpec spec,
            com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneRenderer customRenderer,
            long elapsedMs,
            float loadingProgress,
            boolean showSkipHint
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null) return;
        Font font = mc.font;
        int w = g.guiWidth();
        int h = g.guiHeight();

        // Определяем текущий слайд и его альфа-переход (fade in / fade out)
        List<CutsceneSlide> slides = spec.slides();
        int slideIdx = 0;
        long slideLocalMs = elapsedMs;
        float slideAlpha = 1.0f;

        if (!slides.isEmpty()) {
            long total = spec.totalDurationMs();
            long t = spec.loop() ? (elapsedMs % total) : Math.min(elapsedMs, total - 1);
            long acc = 0L;
            for (int i = 0; i < slides.size(); i++) {
                long dur = slides.get(i).durationMs();
                if (t < acc + dur || i == slides.size() - 1) {
                    slideIdx = i;
                    slideLocalMs = Math.max(0L, t - acc);
                    long fade = slides.get(i).fadeMs();
                    if (fade > 0) {
                        if (slideLocalMs < fade) {
                            slideAlpha = (float) slideLocalMs / fade;
                        } else if (slideLocalMs > dur - fade) {
                            slideAlpha = Math.max(0f, (float) (dur - slideLocalMs) / fade);
                        }
                    }
                    break;
                }
                acc += dur;
            }
        }

        // Если контент-мод зарегистрировал собственный рендерер (видео/шейдер/3D) — вызываем его первым
        LoadingCutsceneRenderContext ctx = new LoadingCutsceneRenderContext(
                g, w, h, elapsedMs, loadingProgress, slideIdx, slideAlpha, spec
        );
        if (customRenderer != null && customRenderer.render(ctx)) {
            drawLetterboxAndProgress(g, font, spec, w, h, elapsedMs, loadingProgress, showSkipHint);
            return;
        }

        // 1. Вертикальный кинематографичный градиент фона (16 полос для плавности без зависимостей от fillGradient)
        drawVerticalGradient(g, 0, 0, w, h, spec.backgroundColor(), spec.gradientBottomColor(), 20);

        // 2. Текстура или покадровая анимация слайда с Ken Burns эффектом
        CutsceneSlide slide = slides.isEmpty() ? null : slides.get(slideIdx);
        boolean drewTexture = false;
        if (slide != null) {
            String texStr = resolveActiveTexture(slide, slideLocalMs);
            if (!texStr.isEmpty()) {
                float u = Math.min(1f, (float) slideLocalMs / Math.max(1L, slide.durationMs()));
                float zoom = slide.zoomStart() + (slide.zoomEnd() - slide.zoomStart()) * u;
                drewTexture = tryDrawTexture(g, texStr, w, h, zoom, slide.panX() * u, slide.panY() * u);
            }
        }

        // 3. Атмосферные парящие частицы света (если нет текстуры или как мягкий акцент)
        if (!drewTexture) {
            drawAmbientMotes(g, w, h, elapsedMs, spec.accentColor());
        }

        // 4. Мягкая затемняющая виньетка снизу под субтитры
        int barH = Math.round(h * spec.letterboxRatio());
        int vignetteTop = Math.max(barH, h - barH - 72);
        g.fill(0, vignetteTop, w, h - barH, 0x8804070D);

        // 5. Заголовок, субтитр с печатной машинкой и совет
        if (slide != null) {
            int alphaByte = Math.max(20, Math.min(255, Math.round(slideAlpha * 255f)));
            int titleColor = (alphaByte << 24) | (spec.accentColor() & 0x00FFFFFF);
            int subColor = (alphaByte << 24) | 0x00E2E8F0;
            int tipColor = (Math.max(16, (alphaByte * 3) / 4) << 24) | 0x0094A3B8;

            int centerY = h / 2 - 14;
            if (!slide.title().isEmpty()) {
                String title = slide.title();
                int tw = font.width(title);
                g.text(font, Component.literal(title), (w - tw) / 2, centerY, titleColor, true);

                // Декоративная акцентная линия под заголовком
                int lineW = Math.min(w - 60, Math.max(80, tw + 24));
                int lx = (w - lineW) / 2;
                g.fill(lx, centerY + 13, lx + lineW, centerY + 14, titleColor);
            }

            if (!slide.subtitle().isEmpty()) {
                String sub = applyTypewriter(slide.subtitle(), slideLocalMs, slide.typewriterCharsPerSec());
                int subY = h - barH - 42;
                g.text(font, Component.literal(sub), (w - font.width(sub)) / 2, subY, subColor, true);
            }

            if (!slide.tip().isEmpty()) {
                int tipY = h - barH - 22;
                String tip = slide.tip();
                g.text(font, Component.literal(tip), (w - font.width(tip)) / 2, tipY, tipColor, false);
            }
        }

        // 6. Чёрные полосы киноэкрана (letterbox) + прогресс-бар + подсказка пропуска
        drawLetterboxAndProgress(g, font, spec, w, h, elapsedMs, loadingProgress, showSkipHint);
    }

    private static void drawLetterboxAndProgress(
            GuiGraphicsExtractor g,
            Font font,
            LoadingCutsceneSpec spec,
            int w,
            int h,
            long elapsedMs,
            float progress,
            boolean showSkipHint
    ) {
        int barH = Math.round(h * spec.letterboxRatio());
        if (barH > 0) {
            g.fill(0, 0, w, barH, 0xFF000000);
            g.fill(0, h - barH, w, h, 0xFF000000);
        }

        float p = progress < 0f
                ? (float) (0.5 + 0.5 * Math.sin(elapsedMs / 650.0))
                : Math.max(0f, Math.min(1f, progress));
        int accent = spec.accentColor() | 0xFF000000;

        switch (spec.progressBarStyle()) {
            case BOTTOM_LINE -> {
                int py = h - 3;
                g.fill(0, py, w, h, 0x661E293B);
                int fillW = Math.round(w * p);
                g.fill(0, py, fillW, h, accent);
            }
            case CINEMATIC_CENTER -> {
                int bw = Math.min(260, w - 40);
                int bx = (w - bw) / 2;
                int by = h - Math.max(12, barH / 2 + 2);
                g.fill(bx, by, bx + bw, by + 4, 0xAA1E293B);
                g.fill(bx, by, bx + Math.round(bw * p), by + 4, accent);
                String pct = Math.round(p * 100f) + "%";
                g.text(font, Component.literal(pct), bx + bw + 6, by - 2, 0xFFCBD5E1, false);
            }
            case MINIMAL_CORNER -> {
                String label = "Загрузка " + Math.round(p * 100f) + "%";
                g.text(font, Component.literal(label), w - font.width(label) - 10, h - 14, 0xFFCBD5E1, false);
            }
            case HIDDEN -> {}
        }

        if (showSkipHint && spec.skippable() && !spec.skipHint().isEmpty()) {
            String hint = spec.skipHint();
            int hx = w - font.width(hint) - 10;
            int hy = Math.max(6, barH > 14 ? (barH - 8) / 2 : 6);
            g.text(font, Component.literal(hint), hx, hy, 0xAA94A3B8, false);
        }
    }

    private static String resolveActiveTexture(CutsceneSlide slide, long slideLocalMs) {
        List<String> frames = slide.frameTextures();
        if (!frames.isEmpty()) {
            int frameIdx = (int) ((slideLocalMs * slide.fps()) / 1000.0) % frames.size();
            return frames.get(Math.max(0, frameIdx));
        }
        return slide.textureId();
    }

    private static String applyTypewriter(String text, long elapsedMs, float charsPerSec) {
        if (charsPerSec <= 0f) return text;
        int visible = (int) ((elapsedMs / 1000.0) * charsPerSec);
        if (visible >= text.length()) return text;
        return text.substring(0, Math.max(0, visible));
    }

    private static void drawVerticalGradient(GuiGraphicsExtractor g, int x, int y, int w, int h, int topArgb, int botArgb, int steps) {
        int ta = (topArgb >>> 24) & 0xFF, tr = (topArgb >>> 16) & 0xFF, tg = (topArgb >>> 8) & 0xFF, tb = topArgb & 0xFF;
        int ba = (botArgb >>> 24) & 0xFF, br = (botArgb >>> 16) & 0xFF, bg = (botArgb >>> 8) & 0xFF, bb = botArgb & 0xFF;
        for (int i = 0; i < steps; i++) {
            float f = (float) i / Math.max(1, steps - 1);
            int a = Math.round(ta + (ba - ta) * f);
            int r = Math.round(tr + (br - tr) * f);
            int gr = Math.round(tg + (bg - tg) * f);
            int b = Math.round(tb + (bb - tb) * f);
            int color = (a << 24) | (r << 16) | (gr << 8) | b;
            int y0 = y + (h * i) / steps;
            int y1 = y + (h * (i + 1)) / steps;
            g.fill(x, y0, x + w, Math.max(y0 + 1, y1), color);
        }
    }

    private static void drawAmbientMotes(GuiGraphicsExtractor g, int w, int h, long elapsedMs, int accentColor) {
        int rgb = accentColor & 0x00FFFFFF;
        double t = elapsedMs / 1000.0;
        for (int i = 0; i < 24; i++) {
            double speed = 8.0 + (i % 5) * 4.5;
            int mx = (int) (((i * 97 + t * speed * (i % 2 == 0 ? 1 : -0.6)) % w + w) % w);
            int my = (int) (((i * 53 - t * (speed * 0.8)) % h + h) % h);
            int size = (i % 3 == 0) ? 2 : 1;
            int alpha = 40 + (int) (35 * (0.5 + 0.5 * Math.sin(t * 2.0 + i)));
            g.fill(mx, my, mx + size, my + size, (alpha << 24) | rgb);
        }
    }

    private static boolean tryDrawTexture(GuiGraphicsExtractor g, String textureIdStr, int w, int h, float zoom, float panX, float panY) {
        try {
            Identifier id = Identifier.tryParse(textureIdStr);
            if (id == null) return false;
            resolveBlitMethod(g.getClass());
            if (blitMethod == null) return false;

            int drawW = Math.round(w * zoom);
            int drawH = Math.round(h * zoom);
            int drawX = (w - drawW) / 2 + Math.round(panX * w);
            int drawY = (h - drawH) / 2 + Math.round(panY * h);

            int params = blitMethod.getParameterCount();
            if (params == 10 && guiTexturedPipeline != null) {
                // blit(RenderPipeline, Identifier, int x, int y, float u, float v, int w, int h, int texW, int texH)
                blitMethod.invoke(g, guiTexturedPipeline, id, drawX, drawY, 0f, 0f, drawW, drawH, drawW, drawH);
                return true;
            }
            return false;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void resolveBlitMethod(Class<?> graphicsClass) {
        if (blitLookupDone) return;
        blitLookupDone = true;
        try {
            Class<?> pipelinesCls = Class.forName("net.minecraft.client.renderer.RenderPipelines");
            guiTexturedPipeline = pipelinesCls.getField("GUI_TEXTURED").get(null);
            for (Method m : graphicsClass.getMethods()) {
                if (!m.getName().equals("blit")) continue;
                Class<?>[] p = m.getParameterTypes();
                if (p.length == 10
                        && p[1] == Identifier.class
                        && p[2] == int.class && p[3] == int.class
                        && p[4] == float.class && p[5] == float.class
                        && p[6] == int.class && p[7] == int.class
                        && p[8] == int.class && p[9] == int.class) {
                    blitMethod = m;
                    break;
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static void writeDefaultTemplate(Path cfgFile) {
        try {
            JsonObject root = new JsonObject();
            root.addProperty("_comment", "NoctoFabric Loading Cutscene Config — редактируй слайды, текстуры (textureId или frameTextures + fps), цвета, полосы letterbox и полосу прогресса. Горячая перезагрузка в игре: /noctocutscene reload");
            root.addProperty("globallyEnabled", true);
            root.addProperty("enabled", false);
            root.addProperty("priority", 100);
            root.addProperty("dimensionFilter", "*");
            root.addProperty("backgroundColor", "#FF070B12");
            root.addProperty("gradientBottomColor", "#FF101B2D");
            root.addProperty("accentColor", "#FF38BDF8");
            root.addProperty("letterboxRatio", 0.10);
            root.addProperty("progressBarStyle", "BOTTOM_LINE");
            root.addProperty("skippable", true);
            root.addProperty("skipHint", "ESC — пропустить");
            root.addProperty("minDurationMs", 0);
            root.addProperty("soundEventId", "");
            root.addProperty("loop", true);

            JsonArray triggers = new JsonArray();
            triggers.add("GAME_STARTUP");
            triggers.add("RESOURCE_RELOAD");
            triggers.add("WORLD_JOIN");
            triggers.add("DIMENSION_CHANGE");
            triggers.add("STORY_EVENT");
            root.add("triggers", triggers);

            JsonArray slides = new JsonArray();

            JsonObject s1 = new JsonObject();
            s1.addProperty("durationMs", 4500);
            s1.addProperty("fadeMs", 700);
            s1.addProperty("textureId", "");
            s1.add("frameTextures", new JsonArray());
            s1.addProperty("fps", 24);
            s1.addProperty("title", "NOCTOFABRIC");
            s1.addProperty("subtitle", "Подготовка мира, чанков и систем ядра...");
            s1.addProperty("tip", "Совет: Укажи textureId или список frameTextures в config/noctofabric_loading_cutscene.json для своей катсцены.");
            s1.addProperty("typewriterCharsPerSec", 44);
            s1.addProperty("zoomStart", 1.0);
            s1.addProperty("zoomEnd", 1.06);
            s1.addProperty("panX", 0.0);
            s1.addProperty("panY", 0.0);
            slides.add(s1);

            JsonObject s2 = new JsonObject();
            s2.addProperty("durationMs", 4500);
            s2.addProperty("fadeMs", 700);
            s2.addProperty("textureId", "");
            s2.add("frameTextures", new JsonArray());
            s2.addProperty("fps", 24);
            s2.addProperty("title", "МИР ПРОБУЖДАЕТСЯ");
            s2.addProperty("subtitle", "Синхронизация состояний, зон и динамического освещения...");
            s2.addProperty("tip", "Совет: /noctocutscene preview — предпросмотр катсцены прямо в игре.");
            s2.addProperty("typewriterCharsPerSec", 44);
            s2.addProperty("zoomStart", 1.0);
            s2.addProperty("zoomEnd", 1.06);
            s2.addProperty("panX", 0.0);
            s2.addProperty("panY", 0.0);
            slides.add(s2);

            root.add("slides", slides);
            Files.writeString(cfgFile, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Exception e) {
            NoctoFabricCore.LOGGER.warn("[NoctoCutscene] Не удалось создать шаблон {}: {}", cfgFile, e.getMessage());
        }
    }

    private static String getStr(JsonObject obj, String key, String def) {
        return obj.has(key) && !obj.get(key).isJsonNull() ? obj.get(key).getAsString() : def;
    }

    private static int parseColor(String hex, int def) {
        try {
            String clean = hex.trim();
            if (clean.startsWith("#")) clean = clean.substring(1);
            if (clean.startsWith("0x") || clean.startsWith("0X")) clean = clean.substring(2);
            if (clean.length() == 6) clean = "FF" + clean;
            return (int) Long.parseLong(clean, 16);
        } catch (Exception e) {
            return def;
        }
    }

    private static ProgressBarStyle parseProgressStyle(String name) {
        try {
            return ProgressBarStyle.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return ProgressBarStyle.BOTTOM_LINE;
        }
    }
}
