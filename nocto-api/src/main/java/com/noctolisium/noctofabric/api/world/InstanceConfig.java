package com.noctolisium.noctofabric.api.world;

/**
 * Конфигурация временного инстанс-измерения (рейд, данж, арена босса).
 */
public record InstanceConfig(
        String instancePrefix,
        String templateDimensionId,
        boolean tickTime,
        int idleAutoCloseSeconds,
        int maxLifetimeSeconds,
        double spawnX,
        double spawnY,
        double spawnZ,
        boolean ephemeralNoDiskSave
) {
    public static InstanceConfig bossArena(String prefix, double spawnX, double spawnY, double spawnZ) {
        return new InstanceConfig(
                prefix,
                "minecraft:overworld",
                false,
                90,
                3600,
                spawnX,
                spawnY,
                spawnZ,
                true
        );
    }

    public static InstanceConfig raidDungeon(String prefix, String templateDimensionId, double spawnX, double spawnY, double spawnZ) {
        return new InstanceConfig(
                prefix,
                templateDimensionId != null ? templateDimensionId : "minecraft:overworld",
                false,
                120,
                7200,
                spawnX,
                spawnY,
                spawnZ,
                true
        );
    }
}
