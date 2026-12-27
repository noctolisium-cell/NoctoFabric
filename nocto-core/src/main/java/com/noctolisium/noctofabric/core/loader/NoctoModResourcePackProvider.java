package com.noctolisium.noctofabric.core.loader;

import com.noctolisium.noctofabric.api.mod.NoctoModManifest;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;

/**
 * Автоматически монтирует папки assets/ (клиент) и data/ (сервер) из всех чистых
 * NoctoFabricMod.json-модов (без fabric.mod.json) прямо в PackRepository Minecraft 26.4.1.
 */
public final class NoctoModResourcePackProvider implements RepositorySource {
    private final PackType packType;

    public NoctoModResourcePackProvider(PackType packType) {
        this.packType = packType;
    }

    @Override
    public void loadPacks(Consumer<Pack> packConsumer) {
        for (NoctoModManifest mod : NoctoModLoader.pureNoctoMods()) {
            Path jarPath = mod.sourcePath();
            if (jarPath == null || !Files.isRegularFile(jarPath)) {
                continue;
            }
            String packId = "noctomod:" + mod.id();
            PackLocationInfo info = new PackLocationInfo(
                    packId,
                    Component.literal(mod.name() + " (NoctoFabric)"),
                    PackSource.BUILT_IN,
                    Optional.empty()
            );
            Pack.ResourcesSupplier supplier = new FilePackResources.FileResourcesSupplier(jarPath);
            PackSelectionConfig selection = new PackSelectionConfig(true, Pack.Position.BOTTOM, false);
            Pack pack = Pack.readMetaAndCreate(info, supplier, packType, selection);
            if (pack != null) {
                packConsumer.accept(pack);
            }
        }
    }
}
