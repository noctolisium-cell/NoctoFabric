package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.gui.NoctoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Перехватывает Gui#setScreen в Minecraft 26.4.1 (через который OptionsScreen открывает VideoSettingsScreen)
 * и подменяет экран на NoctoSettingsScreen (вкладки Апскейлер / FG, Частицы, Графика / Туман).
 */
@Mixin(Gui.class)
public abstract class GuiScreenReplaceMixin {

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true, require = 0)
    private Screen nocto$replaceVideoSettingsInGui(Screen screen) {
        if (screen instanceof VideoSettingsScreen) {
            if (NoctoSettingsScreen.consumeVanillaVideoBypass()) {
                return screen;
            }
            Minecraft mc = Minecraft.getInstance();
            Screen parent = mc != null ? mc.gui.screen() : null;
            return new NoctoSettingsScreen(parent);
        }
        return screen;
    }
}
