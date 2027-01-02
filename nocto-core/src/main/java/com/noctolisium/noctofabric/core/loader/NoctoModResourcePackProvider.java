package com.noctolisium.noctofabric.core.loader;

import com.noctolisium.noctofabric.api.mod.NoctoModManifest;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.AbstractPackMetadataResources;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackMetadataResources;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.repository.RepositorySource;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Автоматически монтирует папки assets/ (клиент) и data/ (сервер) из всех чистых
 * NoctoFabricMod.json-модов (без fabric.mod.json) прямо в PackRepository Minecraft 26.4.1.
 * Если в моде отсутствует pack.mcmeta или указан устаревший формат (< 82), синтезирует
 * виртуальный pack.mcmeta (min_format: 82, max_format: 999) из NoctoFabricMod.json.
 */
public final class NoctoModResourcePackProvider implements RepositorySource {
    private static final int MIN_MC_26_4_PACK_FORMAT = 82;
    private static final int MAX_SUPPORTED_PACK_FORMAT = 999;

    private final PackType packType;

    public NoctoModResourcePackProvider(PackType packType) {
        this.packType = packType;
    }

    @Override
    public void loadPacks(Consumer<Pack> packConsumer) {
        for (NoctoModManifest mod : NoctoModLoader.pureNoctoMods()) {
            Path sourcePath = mod.sourcePath();
            if (sourcePath == null) {
                continue;
            }
            Pack.ResourcesSupplier baseSupplier;
            if (Files.isRegularFile(sourcePath)) {
                baseSupplier = new FilePackResources.FileResourcesSupplier(sourcePath);
            } else if (Files.isDirectory(sourcePath)) {
                baseSupplier = new PathPackResources.PathResourcesSupplier(sourcePath);
            } else {
                continue;
            }

            byte[] virtualMetaBytes = buildVirtualPackMcmeta(mod);
            Pack.ResourcesSupplier wrappedSupplier = new Pack.ResourcesSupplier() {
                @Override
                public PackMetadataResources openMetadata(PackLocationInfo info) {
                    return new VirtualMetaResources(baseSupplier.openMetadata(info), virtualMetaBytes, mod.id());
                }

                @Override
                public Stream<PackResources> openResources(PackLocationInfo info, Pack.Metadata metadata) {
                    return baseSupplier.openResources(info, metadata);
                }
            };

            String packId = "noctomod:" + mod.id();
            PackLocationInfo info = new PackLocationInfo(
                    packId,
                    Component.literal(mod.name() + " (NoctoFabric)"),
                    PackSource.BUILT_IN,
                    Optional.empty()
            );
            PackSelectionConfig selection = new PackSelectionConfig(true, Pack.Position.BOTTOM, false);
            try {
                Pack pack = Pack.readMetaAndCreate(info, wrappedSupplier, packType, selection);
                if (pack != null) {
                    packConsumer.accept(pack);
                } else {
                    NoctoFabricCore.LOGGER.warn(
                            "[NoctoModResourcePack] Pack.readMetaAndCreate вернул null для мода '{}' ({}, type={})",
                            mod.id(), sourcePath, packType
                    );
                }
            } catch (Throwable t) {
                NoctoFabricCore.LOGGER.error(
                        "[NoctoModResourcePack] Ошибка монтирования ресурсов мода '{}' ({}): {}",
                        mod.id(), sourcePath, t.getMessage(), t
                );
            }
        }
    }

    private static byte[] buildVirtualPackMcmeta(NoctoModManifest mod) {
        String desc = (mod.name() != null && !mod.name().isBlank() ? mod.name() : mod.id())
                + " (NoctoFabric " + (mod.version() != null ? mod.version() : "") + ")";
        String escaped = desc.replace("\\", "\\\\").replace("\"", "\\\"");
        String json = "{\n"
                + "  \"pack\": {\n"
                + "    \"pack_format\": " + MIN_MC_26_4_PACK_FORMAT + ",\n"
                + "    \"min_format\": " + MIN_MC_26_4_PACK_FORMAT + ",\n"
                + "    \"max_format\": " + MAX_SUPPORTED_PACK_FORMAT + ",\n"
                + "    \"supported_formats\": [" + MIN_MC_26_4_PACK_FORMAT + ", " + MAX_SUPPORTED_PACK_FORMAT + "],\n"
                + "    \"description\": \"" + escaped + "\"\n"
                + "  }\n"
                + "}\n";
        return json.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Обёртка над AbstractPackMetadataResources: подставляет виртуальный pack.mcmeta (min_format: 82, max_format: 999),
     * если файл отсутствует в JAR/папке мода или в нём нет актуального формата 26.4.1+.
     */
    private static final class VirtualMetaResources extends AbstractPackMetadataResources {
        private final PackMetadataResources delegate;
        private final byte[] virtualPackMcmeta;
        private final String modId;

        VirtualMetaResources(PackMetadataResources delegate, byte[] virtualPackMcmeta, String modId) {
            super(delegate.location());
            this.delegate = delegate;
            this.virtualPackMcmeta = virtualPackMcmeta;
            this.modId = modId;
        }

        @Override
        public IoSupplier<InputStream> getRootResource(String... elements) {
            if (elements != null && elements.length == 1 && "pack.mcmeta".equals(elements[0])) {
                IoSupplier<InputStream> real = delegate.getRootResource(elements);
                if (real == null) {
                    return () -> new ByteArrayInputStream(virtualPackMcmeta);
                }
                try (InputStream in = real.get()) {
                    String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                    if (isCompatiblePackMcmeta(content)) {
                        byte[] realBytes = content.getBytes(StandardCharsets.UTF_8);
                        return () -> new ByteArrayInputStream(realBytes);
                    }
                    NoctoFabricCore.LOGGER.info(
                            "[NoctoModResourcePack] Мод '{}': устаревший pack.mcmeta заменён виртуальным (min_format={}, max_format={})",
                            modId, MIN_MC_26_4_PACK_FORMAT, MAX_SUPPORTED_PACK_FORMAT
                    );
                    return () -> new ByteArrayInputStream(virtualPackMcmeta);
                } catch (IOException e) {
                    NoctoFabricCore.LOGGER.warn(
                            "[NoctoModResourcePack] Ошибка чтения pack.mcmeta мода '{}': {} — используется виртуальный.",
                            modId, e.getMessage()
                    );
                    return () -> new ByteArrayInputStream(virtualPackMcmeta);
                }
            }
            return delegate.getRootResource(elements);
        }

        private static boolean isCompatiblePackMcmeta(String json) {
            if (json == null || json.isBlank()) {
                return false;
            }
            return json.contains("\"min_format\"") && !json.contains("\"min_format\": 0");
        }

        @Override
        public void close() {
            delegate.close();
        }
    }
}
