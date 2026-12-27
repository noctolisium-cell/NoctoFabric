package com.noctolisium.noctofabric.core.world;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ProgressListener;
import net.minecraft.world.level.CustomSpawner;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelStorageSource;
import net.minecraft.world.level.storage.ServerLevelData;

import java.util.List;
import java.util.concurrent.Executor;

/**
 * Временное изолированное измерение для рейдов и арен боссов (Minecraft 26.4.1).
 * В режиме ephemeralNoDiskSave=true полностью отключает запись чанков на диск —
 * нулевая нагрузка на I/O во время боя и мгновенное удаление без подвисаний.
 */
public final class NoctoInstanceLevel extends ServerLevel {
    private final boolean ephemeralNoDiskSave;

    public NoctoInstanceLevel(
            MinecraftServer server,
            Executor executor,
            LevelStorageSource.LevelStorageAccess levelStorage,
            ServerLevelData levelData,
            ResourceKey<Level> dimension,
            LevelStem levelStem,
            List<CustomSpawner> customSpawners,
            boolean tickTime,
            boolean ephemeralNoDiskSave
    ) {
        super(server, executor, levelStorage, levelData, dimension, levelStem, customSpawners, tickTime);
        this.ephemeralNoDiskSave = ephemeralNoDiskSave;
        this.noSave = ephemeralNoDiskSave;
    }

    public boolean isEphemeralNoDiskSave() {
        return ephemeralNoDiskSave;
    }

    @Override
    public void save(ProgressListener progress, boolean flush, boolean skipSave) {
        if (ephemeralNoDiskSave) {
            return;
        }
        super.save(progress, flush, skipSave);
    }
}
