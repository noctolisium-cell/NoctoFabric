package com.noctolisium.noctofabric.api.mod;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Дескриптор нативного мода NoctoFabric, читаемый из файла NoctoFabricMod.json в корне JAR-архива.
 * Моды с NoctoFabricMod.json работают без fabric.mod.json и загружаются напрямую через NoctoModLoader.
 */
public record NoctoModManifest(
        int schemaVersion,
        String id,
        String version,
        String name,
        String description,
        List<String> authors,
        String license,
        String homepage,
        String sources,
        String email,
        String noctoApi,
        String minecraft,
        List<String> mainEntrypoints,
        List<String> clientEntrypoints,
        List<String> serverEntrypoints,
        List<String> mixins,
        String accessWidener,
        Map<String, String> depends,
        Path sourcePath
) {}
