package com.noctolisium.noctofabric.core.mixin;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Доступ к приватному полю Entity.invulnerableTime и защищённому методу Entity.markHurt() в Minecraft 26.4.1.
 */
@Mixin(Entity.class)
public interface EntityAccessor {
    @Accessor("invulnerableTime")
    void nocto$setInvulnerableTime(int ticks);

    @Invoker("markHurt")
    void nocto$markHurt();
}
