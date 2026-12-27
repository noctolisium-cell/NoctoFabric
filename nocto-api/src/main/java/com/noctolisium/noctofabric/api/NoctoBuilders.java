package com.noctolisium.noctofabric.api;

import com.noctolisium.noctofabric.api.cutscene.CutsceneSlide;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneRenderer;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneSpec;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneTrigger;
import com.noctolisium.noctofabric.api.cutscene.NoctoLoadingCutsceneRegistry;
import com.noctolisium.noctofabric.api.cutscene.ProgressBarStyle;
import com.noctolisium.noctofabric.api.ui.NoctoScreenRegistry;
import com.noctolisium.noctofabric.api.ui.ScreenButtonAnchor;
import com.noctolisium.noctofabric.api.ui.ScreenButtonModifier;
import com.noctolisium.noctofabric.api.ui.ScreenButtonSpec;
import com.noctolisium.noctofabric.api.ui.ScreenTarget;

import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.item.ItemRarityTier;
import com.noctolisium.noctofabric.api.render.NoctoDynamicLightRegistry;
import com.noctolisium.noctofabric.api.state.StateScope;
import com.noctolisium.noctofabric.api.state.StateTriggerRule;
import com.noctolisium.noctofabric.api.weapon.WeaponArchetype;
import com.noctolisium.noctofabric.api.world.ZoneDefinition;
import com.noctolisium.noctofabric.api.world.ZoneFlag;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Компактные fluent-билдеры NoctoFabric API: позволяют контент-модам описывать оружие,
 * сюжетные/боссовые триггеры, зоны и динамическое освещение за 2–5 строк без шаблонного кода.
 * Сама игровая логика остаётся в контент-моде, а ядро даёт только чистые примитивы.
 */
public final class NoctoBuilders {
    private NoctoBuilders() {}

    public static WeaponBuilder weapon(String archetypeId) {
        return new WeaponBuilder(archetypeId);
    }

    public static TriggerBuilder trigger(String triggerId) {
        return new TriggerBuilder(triggerId);
    }

    public static ZoneDefinition zoneSphere(
            String zoneId, String dimensionId,
            double x, double y, double z, double radius,
            int priority, ZoneFlag... flags
    ) {
        return new ZoneDefinition(
                zoneId, zoneId, dimensionId, ZoneDefinition.Shape.SPHERE,
                x, y, z, radius, 0.0, 0.0, priority, combineFlags(flags)
        );
    }

    public static ZoneDefinition zoneBox(
            String zoneId, String dimensionId,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            int priority, ZoneFlag... flags
    ) {
        return new ZoneDefinition(
                zoneId, zoneId, dimensionId, ZoneDefinition.Shape.AABB,
                Math.min(minX, maxX), Math.min(minY, maxY), Math.min(minZ, maxZ),
                Math.max(minX, maxX), Math.max(minY, maxY), Math.max(minZ, maxZ),
                priority, combineFlags(flags)
        );
    }

    public static void lightItem(String itemId, int luminance) {
        NoctoDynamicLightRegistry.registerItemLight(itemId, luminance);
    }

    public static void lightEntity(String entityId, int luminance) {
        NoctoDynamicLightRegistry.registerEntityLight(entityId, luminance);
    }

    private static int combineFlags(ZoneFlag... flags) {
        int mask = 0;
        if (flags != null) {
            for (ZoneFlag f : flags) {
                if (f != null) {
                    mask |= f.bit();
                }
            }
        }
        return mask;
    }

    public static final class WeaponBuilder {
        private final String id;
        private String weaponClass = "sword";
        private ItemRarityTier rarity = ItemRarityTier.COMMON;
        private NoctoDamageType damageType = NoctoDamageType.PHYSICAL;
        private double baseAtk = 10.0;
        private double atkPerLevel = 1.5;
        private double critChance = 0.05;
        private double critMultiplier = 1.5;
        private double attackSpeed = 1.6;
        private double staggerMultiplier = 1.0;
        private String hitboxShape = "OBB";
        private double hitboxRange = 3.2;
        private double hitboxWidth = 1.2;
        private double hitboxAngleDeg = 90.0;
        private final List<String> tags = new ArrayList<>();

        private WeaponBuilder(String id) {
            this.id = id;
        }

        public WeaponBuilder weaponClass(String cls) { this.weaponClass = cls; return this; }
        public WeaponBuilder rarity(ItemRarityTier r) { this.rarity = r; return this; }
        public WeaponBuilder element(NoctoDamageType dt) { this.damageType = dt; return this; }
        public WeaponBuilder atk(double base, double perLevel) { this.baseAtk = base; this.atkPerLevel = perLevel; return this; }
        public WeaponBuilder crit(double chance, double multiplier) { this.critChance = chance; this.critMultiplier = multiplier; return this; }
        public WeaponBuilder speed(double speed) { this.attackSpeed = speed; return this; }
        public WeaponBuilder stagger(double mult) { this.staggerMultiplier = mult; return this; }
        public WeaponBuilder obb(double range, double width) { this.hitboxShape = "OBB"; this.hitboxRange = range; this.hitboxWidth = width; return this; }
        public WeaponBuilder cone(double range, double angleDeg) { this.hitboxShape = "CONE"; this.hitboxRange = range; this.hitboxAngleDeg = angleDeg; return this; }
        public WeaponBuilder ring(double innerWidth, double outerRange) { this.hitboxShape = "RING"; this.hitboxWidth = innerWidth; this.hitboxRange = outerRange; return this; }
        public WeaponBuilder tag(String... t) { if (t != null) this.tags.addAll(List.of(t)); return this; }

        public WeaponArchetype build() {
            return new WeaponArchetype(
                    id, weaponClass, rarity, damageType,
                    baseAtk, atkPerLevel, critChance, critMultiplier,
                    attackSpeed, staggerMultiplier,
                    hitboxShape, hitboxRange, hitboxWidth, hitboxAngleDeg,
                    tags
            );
        }
    }

    public static final class TriggerBuilder {
        private final String id;
        private StateTriggerRule.TriggerKind kind = StateTriggerRule.TriggerKind.CUSTOM_EVENT;
        private String matchTarget = "*";
        private double maxHpPct = 0.5;
        private final Map<String, String> requireStates = new LinkedHashMap<>();
        private final List<StateTriggerRule.StateMutation> mutations = new ArrayList<>();
        private String environmentTag = "";
        private String emitCustomEvent = "";
        private boolean once = true;

        private TriggerBuilder(String id) {
            this.id = id;
        }

        public TriggerBuilder onZoneEnter(String zoneId) {
            this.kind = StateTriggerRule.TriggerKind.ZONE_ENTER;
            this.matchTarget = zoneId;
            return this;
        }

        public TriggerBuilder onZoneLeave(String zoneId) {
            this.kind = StateTriggerRule.TriggerKind.ZONE_LEAVE;
            this.matchTarget = zoneId;
            return this;
        }

        public TriggerBuilder onHpBelow(String entityIdOrStar, double hpFraction) {
            this.kind = StateTriggerRule.TriggerKind.ENTITY_HP_BELOW;
            this.matchTarget = entityIdOrStar;
            this.maxHpPct = hpFraction;
            return this;
        }

        public TriggerBuilder onStateChanged(String key) {
            this.kind = StateTriggerRule.TriggerKind.STATE_CHANGED;
            this.matchTarget = key;
            return this;
        }

        public TriggerBuilder onCustomEvent(String eventId) {
            this.kind = StateTriggerRule.TriggerKind.CUSTOM_EVENT;
            this.matchTarget = eventId;
            return this;
        }

        public TriggerBuilder requireState(String key, String value) {
            this.requireStates.put(key, value);
            return this;
        }

        public TriggerBuilder setState(StateScope scope, String key, String value) {
            this.mutations.add(new StateTriggerRule.StateMutation(scope, key, value));
            return this;
        }

        public TriggerBuilder setEnvironment(String envTag) {
            this.environmentTag = envTag == null ? "" : envTag;
            return this;
        }

        public TriggerBuilder emit(String customEventId) {
            this.emitCustomEvent = customEventId == null ? "" : customEventId;
            return this;
        }

        public TriggerBuilder repeatable() {
            this.once = false;
            return this;
        }

        public StateTriggerRule build() {
            return new StateTriggerRule(
                    id, kind, matchTarget, maxHpPct,
                    Map.copyOf(requireStates), List.copyOf(mutations),
                    environmentTag, emitCustomEvent, once
            );
        }
    }

    /**
     * Fluent-билдер загрузочной катсцены для контент-модов (5 строк вместо сотен строк рендера).
     */
    public static LoadingCutsceneBuilder loadingCutscene(String id) {
        return new LoadingCutsceneBuilder(id);
    }

    public static final class LoadingCutsceneBuilder {
        private final String id;
        private boolean enabled = true;
        private int priority = 200;
        private final java.util.Set<LoadingCutsceneTrigger> triggers = java.util.EnumSet.of(
                LoadingCutsceneTrigger.WORLD_JOIN,
                LoadingCutsceneTrigger.DIMENSION_CHANGE,
                LoadingCutsceneTrigger.STORY_EVENT
        );
        private String dimensionFilter = "*";
        private final java.util.List<CutsceneSlide> slides = new java.util.ArrayList<>();
        private int backgroundColor = 0xFF070B12;
        private int gradientBottomColor = 0xFF101B2D;
        private int accentColor = 0xFF38BDF8;
        private float letterboxRatio = 0.10f;
        private ProgressBarStyle progressBarStyle = ProgressBarStyle.BOTTOM_LINE;
        private boolean skippable = true;
        private String skipHint = "ESC — пропустить";
        private long minDurationMs = 0L;
        private String soundEventId = "";
        private boolean loop = true;
        private LoadingCutsceneRenderer customRenderer = null;

        private LoadingCutsceneBuilder(String id) {
            this.id = id;
        }

        public LoadingCutsceneBuilder priority(int priority) { this.priority = priority; return this; }
        public LoadingCutsceneBuilder enabled(boolean enabled) { this.enabled = enabled; return this; }
        public LoadingCutsceneBuilder dimension(String dimensionId) { this.dimensionFilter = dimensionId; return this; }
        public LoadingCutsceneBuilder triggers(LoadingCutsceneTrigger... list) {
            this.triggers.clear();
            java.util.Collections.addAll(this.triggers, list);
            return this;
        }
        public LoadingCutsceneBuilder colors(int bgTopArgb, int bgBottomArgb, int accentArgb) {
            this.backgroundColor = bgTopArgb;
            this.gradientBottomColor = bgBottomArgb;
            this.accentColor = accentArgb;
            return this;
        }
        public LoadingCutsceneBuilder letterbox(float ratio) { this.letterboxRatio = ratio; return this; }
        public LoadingCutsceneBuilder progressBar(ProgressBarStyle style) { this.progressBarStyle = style; return this; }
        public LoadingCutsceneBuilder skippable(boolean skippable, String hint) {
            this.skippable = skippable;
            if (hint != null) this.skipHint = hint;
            return this;
        }
        public LoadingCutsceneBuilder minDurationMs(long ms) { this.minDurationMs = ms; return this; }
        public LoadingCutsceneBuilder sound(String soundEventId) { this.soundEventId = soundEventId; return this; }
        public LoadingCutsceneBuilder loop(boolean loop) { this.loop = loop; return this; }
        public LoadingCutsceneBuilder customRenderer(LoadingCutsceneRenderer renderer) { this.customRenderer = renderer; return this; }
        public LoadingCutsceneBuilder slide(CutsceneSlide slide) { if (slide != null) this.slides.add(slide); return this; }
        public LoadingCutsceneBuilder slide(String title, String subtitle, String tip, long durationMs) {
            this.slides.add(CutsceneSlide.simple(title, subtitle, tip, durationMs));
            return this;
        }
        public LoadingCutsceneBuilder textureSlide(String textureId, String title, String subtitle, long durationMs) {
            this.slides.add(CutsceneSlide.withTexture(textureId, title, subtitle, durationMs));
            return this;
        }
        public LoadingCutsceneBuilder animatedSlide(java.util.List<String> frames, float fps, String title, String subtitle, long durationMs) {
            this.slides.add(CutsceneSlide.animatedFrames(frames, fps, title, subtitle, durationMs));
            return this;
        }

        public LoadingCutsceneSpec build() {
            return new LoadingCutsceneSpec(
                    id, enabled, priority, triggers, dimensionFilter, slides,
                    backgroundColor, gradientBottomColor, accentColor, letterboxRatio,
                    progressBarStyle, skippable, skipHint, minDurationMs, soundEventId, loop
            );
        }

        public LoadingCutsceneSpec register() {
            LoadingCutsceneSpec spec = build();
            NoctoLoadingCutsceneRegistry.register(spec, customRenderer);
            return spec;
        }
    }

    /**
     * Fluent-билдер для добавления кнопки на любой экран Minecraft (OptionsScreen, TitleScreen, PauseScreen и др.)
     * без написания Mixin.
     */
    public static ScreenButtonBuilder screenButton(String id) {
        return new ScreenButtonBuilder(id);
    }

    /**
     * Fluent-билдер для скрытия или переименования существующей кнопки на любом экране Minecraft.
     */
    public static ScreenModifierBuilder screenModifier(String id) {
        return new ScreenModifierBuilder(id);
    }

    public static final class ScreenButtonBuilder {
        private final String id;
        private ScreenTarget target = ScreenTarget.OPTIONS;
        private String customScreenClass = "";
        private ScreenButtonAnchor anchor = ScreenButtonAnchor.TOP_RIGHT;
        private int gridAfterIndex = 4;
        private int offsetX = 6;
        private int offsetY = 6;
        private int width = 150;
        private int height = 20;
        private int priority = 100;
        private java.util.function.Supplier<String> labelSupplier = () -> "Button";
        private java.util.function.Consumer<Object> onClick = s -> {};
        private java.util.function.BooleanSupplier visibleWhen = () -> true;

        private ScreenButtonBuilder(String id) {
            this.id = id;
        }

        public ScreenButtonBuilder onScreen(ScreenTarget target) { this.target = target; return this; }
        public ScreenButtonBuilder onCustomScreen(String className) {
            this.target = ScreenTarget.CUSTOM;
            this.customScreenClass = className;
            return this;
        }
        public ScreenButtonBuilder insertInGridAfter(int index) {
            this.anchor = ScreenButtonAnchor.GRID_AFTER_INDEX;
            this.gridAfterIndex = index;
            return this;
        }
        public ScreenButtonBuilder anchor(ScreenButtonAnchor anchor, int offsetX, int offsetY) {
            this.anchor = anchor;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
            return this;
        }
        public ScreenButtonBuilder size(int width, int height) { this.width = width; this.height = height; return this; }
        public ScreenButtonBuilder priority(int priority) { this.priority = priority; return this; }
        public ScreenButtonBuilder label(String text) { this.labelSupplier = () -> text; return this; }
        public ScreenButtonBuilder label(java.util.function.Supplier<String> supplier) { this.labelSupplier = supplier; return this; }
        public ScreenButtonBuilder onClick(java.util.function.Consumer<Object> action) { this.onClick = action; return this; }
        public ScreenButtonBuilder visibleWhen(java.util.function.BooleanSupplier condition) { this.visibleWhen = condition; return this; }

        public ScreenButtonSpec build() {
            return new ScreenButtonSpec(
                    id, target, customScreenClass, anchor, gridAfterIndex,
                    offsetX, offsetY, width, height, priority,
                    labelSupplier, onClick, visibleWhen
            );
        }

        public ScreenButtonSpec register() {
            ScreenButtonSpec spec = build();
            NoctoScreenRegistry.registerButton(spec);
            return spec;
        }
    }

    public static final class ScreenModifierBuilder {
        private final String id;
        private ScreenTarget target = ScreenTarget.TITLE;
        private String customScreenClass = "";
        private String matchTextContains = "";
        private boolean hide = false;
        private String newLabel = "";
        private int priority = 100;

        private ScreenModifierBuilder(String id) {
            this.id = id;
        }

        public ScreenModifierBuilder onScreen(ScreenTarget target) { this.target = target; return this; }
        public ScreenModifierBuilder onCustomScreen(String className) {
            this.target = ScreenTarget.CUSTOM;
            this.customScreenClass = className;
            return this;
        }
        public ScreenModifierBuilder matchText(String substring) { this.matchTextContains = substring; return this; }
        public ScreenModifierBuilder hide() { this.hide = true; return this; }
        public ScreenModifierBuilder renameTo(String newLabel) { this.newLabel = newLabel; return this; }
        public ScreenModifierBuilder priority(int priority) { this.priority = priority; return this; }

        public ScreenButtonModifier register() {
            ScreenButtonModifier mod = new ScreenButtonModifier(
                    id, target, customScreenClass, matchTextContains, hide, newLabel, priority
            );
            NoctoScreenRegistry.registerModifier(mod);
            return mod;
        }
    }
}
