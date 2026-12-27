package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.core.client.gui.NoctoSettingsScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.VideoSettingsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Перехватывает открытие ванильного экрана VideoSettingsScreen (из меню Настройки -> Настройки графики)
 * и открывает вместо него переделанный экран настроек NoctoSettingsScreen (в стиле Sodium / Sodium Extra).
 * Если пользователь явно нажал «Ванильная графика» внутри NoctoSettingsScreen — пропускает один раз.
 */
@Mixin(Minecraft.class)
public abstract class VideoSettingsReplaceMixin {

    @ModifyVariable(method = "setScreenAndShow", at = @At("HEAD"), argsOnly = true, require = 0)
    private Screen nocto$replaceVideoSettingsScreen(Screen screen) {
        if (screen instanceof VideoSettingsScreen) {
            if (NoctoSettingsScreen.consumeVanillaVideoBypass()) {
                return screen;
            }
            Minecraft mc = (Minecraft) (Object) this;
            return new NoctoSettingsScreen(mc.gui.screen());
        }
        return screen;
    }
}
