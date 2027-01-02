package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Расширяет клиентский ползунок дальности прорисовки (options.renderDistance) с 32 до 127 чанков
 * (максимум signed byte в сетевом пакете ClientInformation — значение 128 переполняется в -128
 * и сервер сбрасывает прогрузку до 2 чанков) до загрузки options.txt.
 */
@Mixin(Options.class)
public abstract class ExtendedRenderDistanceMixin {

    @Shadow
    @Final
    @Mutable
    private OptionInstance<Integer> renderDistance;

    @Unique
    private boolean nocto$renderDistanceUncapped = false;

    @Inject(method = "load", at = @At("HEAD"), require = 0)
    private void nocto$uncapRenderDistanceBeforeLoad(CallbackInfo ci) {
        if (nocto$renderDistanceUncapped || this.renderDistance == null) {
            return;
        }
        nocto$renderDistanceUncapped = true;

        int current = this.renderDistance.get();
        // Максимум 127 (Byte.MAX_VALUE): при 128 клиент отправляет (byte)128 == -128 на сервер.
        int maxChunks = 127;
        this.renderDistance = new OptionInstance<>(
                "options.renderDistance",
                OptionInstance.noTooltip(),
                (caption, value) -> Options.genericValueLabel(caption, Component.translatable("options.chunks", value)),
                new OptionInstance.IntRange(2, maxChunks),
                Math.clamp(current, 2, maxChunks),
                value -> {
                    int clamped = Math.clamp(value, 2, 127);
                    if (clamped > NoctoGraphicsConfig.maxRenderDistance()) {
                        NoctoGraphicsConfig.setMaxRenderDistance(clamped);
                    }
                    ((Options) (Object) this).broadcastOptions();
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.levelRenderer != null) {
                        for (String m : new String[]{"needsUpdate", "allChanged"}) {
                            try {
                                mc.levelRenderer.getClass().getMethod(m).invoke(mc.levelRenderer);
                                break;
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                }
        );
    }
}
