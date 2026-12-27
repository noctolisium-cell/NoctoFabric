package com.noctolisium.noctofabric.core;

import com.noctolisium.noctofabric.core.loader.NoctoModLoader;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.patch.NoctoPatchEngine;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/**
 * Ранняя точка входа (preLaunch): поднимает мост с Rust-ядром, сканирует .noctopatch
 * и NoctoFabricMod.json до загрузки классов Minecraft.
 */
public final class NoctoPreLaunch implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        System.out.println("[NoctoFabric] PreLaunch: инициализация Rust-слоя, NoctoPatch и NoctoFabricMod.json...");
        NoctoNativeBridge.init();
        NoctoPatchEngine.ensureDiscovered(FabricLoader.getInstance().getGameDir());
        NoctoModLoader.discoverInPreLaunch();
    }
}
