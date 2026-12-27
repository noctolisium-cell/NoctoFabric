package com.noctolisium.noctofabric.core.client.gui;

import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneRenderer;
import com.noctolisium.noctofabric.api.cutscene.LoadingCutsceneSpec;
import com.noctolisium.noctofabric.core.client.cutscene.NoctoLoadingCutsceneEngine;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Полноэкранный плеер катсцены NoctoFabric:
 * используется для сюжетных/вступительных катсцен из контент-модов и предпросмотра (/noctocutscene preview).
 */
public final class NoctoCutsceneScreen extends Screen {
    private final LoadingCutsceneSpec spec;
    private final LoadingCutsceneRenderer customRenderer;
    private final Screen returnScreen;
    private final Runnable onFinished;
    private final long startedAtMs;
    private boolean finished = false;

    public NoctoCutsceneScreen(
            LoadingCutsceneSpec spec,
            LoadingCutsceneRenderer customRenderer,
            Screen returnScreen,
            Runnable onFinished
    ) {
        super(Component.literal("NoctoFabric Cutscene"));
        this.spec = spec;
        this.customRenderer = customRenderer;
        this.returnScreen = returnScreen;
        this.onFinished = onFinished;
        this.startedAtMs = System.currentTimeMillis();
    }

    public static void play(
            LoadingCutsceneSpec spec,
            LoadingCutsceneRenderer customRenderer,
            Screen returnScreen,
            Runnable onFinished
    ) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && spec != null) {
            mc.setScreenAndShow(new NoctoCutsceneScreen(spec, customRenderer, returnScreen, onFinished));
        }
    }

    @Override
    protected void init() {
        clearWidgets();
        if (spec.skippable()) {
            addRenderableWidget(Button.builder(
                    Component.literal("Пропустить"),
                    b -> finishCutscene()
            ).bounds(this.width - 96, 8, 88, 18).build());
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        long elapsed = Math.max(0L, System.currentTimeMillis() - startedAtMs);
        long total = Math.max(spec.totalDurationMs(), spec.minDurationMs());
        float progress = Math.min(1.0f, (float) elapsed / Math.max(1L, total));

        NoctoLoadingCutsceneEngine.renderCutsceneFrame(g, spec, customRenderer, elapsed, progress, true);
        super.extractRenderState(g);

        if (!spec.loop() && elapsed >= total && !finished) {
            finishCutscene();
        }
    }

    @Override
    public boolean shouldCloseOnEsc() {
        return spec.skippable();
    }

    @Override
    public void onClose() {
        if (spec.skippable()) {
            finishCutscene();
        }
    }

    private void finishCutscene() {
        if (finished) return;
        finished = true;
        if (this.minecraft != null) {
            this.minecraft.setScreenAndShow(this.returnScreen);
        }
        if (this.onFinished != null) {
            this.onFinished.run();
        }
    }
}
