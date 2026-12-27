package com.noctolisium.noctofabric.api.mod;

/**
 * Основная (общая) точка входа нативного мода NoctoFabric (секция entrypoints.main в NoctoFabricMod.json).
 */
@FunctionalInterface
public interface NoctoModInitializer {
    void onNoctoInit(NoctoModContext context);
}
