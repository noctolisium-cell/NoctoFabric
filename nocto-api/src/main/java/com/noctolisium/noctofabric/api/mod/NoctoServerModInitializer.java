package com.noctolisium.noctofabric.api.mod;

/**
 * Серверная точка входа нативного мода NoctoFabric (секция entrypoints.server в NoctoFabricMod.json).
 */
@FunctionalInterface
public interface NoctoServerModInitializer {
    void onNoctoServerInit(NoctoModContext context);
}
