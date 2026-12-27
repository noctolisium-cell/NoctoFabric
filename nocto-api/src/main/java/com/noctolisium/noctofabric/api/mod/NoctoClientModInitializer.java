package com.noctolisium.noctofabric.api.mod;

/**
 * Клиентская точка входа нативного мода NoctoFabric (секция entrypoints.client в NoctoFabricMod.json).
 */
@FunctionalInterface
public interface NoctoClientModInitializer {
    void onNoctoClientInit(NoctoModContext context);
}
