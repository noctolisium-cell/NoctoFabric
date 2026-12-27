package com.noctolisium.noctoloader;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Универсальное описание мода, обнаруженного NoctoLoader или внешним {@link NoctoLoaderPlugin}.
 */
public record NoctoDiscoveredMod(
        String id,
        String version,
        String name,
        String description,
        String format,
        String license,
        List<String> authors,
        Path jarPath,
        List<String> mixinConfigs,
        String accessWidener,
        Map<String, List<String>> entrypoints,
        Map<String, String> depends
) {
    public NoctoDiscoveredMod {
        id = id == null ? "" : id.trim();
        version = version == null || version.isBlank() ? "0.0.0" : version.trim();
        name = name == null || name.isBlank() ? id : name.trim();
        description = description == null ? "" : description;
        format = format == null || format.isBlank() ? "nocto" : format.trim();
        license = license == null || license.isBlank() ? "Unknown" : license.trim();
        authors = authors == null ? List.of() : List.copyOf(authors);
        mixinConfigs = mixinConfigs == null ? List.of() : List.copyOf(mixinConfigs);
        accessWidener = accessWidener == null ? "" : accessWidener.trim();
        entrypoints = entrypoints == null ? Map.of() : Map.copyOf(entrypoints);
        depends = depends == null ? Map.of() : Map.copyOf(depends);
    }
}
