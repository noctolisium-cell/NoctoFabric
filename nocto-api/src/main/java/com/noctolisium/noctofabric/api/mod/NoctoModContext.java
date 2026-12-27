package com.noctolisium.noctofabric.api.mod;

import java.nio.file.Path;

/**
 * Контекст инициализации, передаваемый каждому моду NoctoFabric (с NoctoFabricMod.json).
 */
public record NoctoModContext(
        NoctoModManifest manifest,
        Path gameDir,
        Path configDir,
        boolean clientSide
) {}
