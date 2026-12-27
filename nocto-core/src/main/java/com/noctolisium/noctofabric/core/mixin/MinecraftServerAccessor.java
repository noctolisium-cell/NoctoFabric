package com.noctolisium.noctofabric.core.mixin;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;
import java.util.concurrent.Executor;

/**
 * Accessor-миксин для безопасной регистрации и удаления временных ServerLevel в рантайме.
 */
@Mixin(MinecraftServer.class)
public interface MinecraftServerAccessor {
    @Accessor("levels")
    Map<ResourceKey<Level>, ServerLevel> nocto$getLevels();

    @Accessor("executor")
    Executor nocto$getExecutor();

    @Accessor("storageSource")
    LevelStorageSource.LevelStorageAccess nocto$getStorageSource();
}
