package com.noctolisium.noctofabric.core.mixin.client;

import com.noctolisium.noctofabric.api.render.NoctoGraphicsConfig;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Клиентский Mixin гибкой фильтрации частиц (аналог Sodium Extra) на уровне ParticleEngine:
 * отсекает отключённые категории, конкретные ID частиц и применяет particleSpawnScale до аллокации объекта Particle.
 */
@Mixin(ParticleEngine.class)
public abstract class ParticleCullingMixin {

    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true)
    private void nocto$filterParticle(
            ParticleOptions options,
            double x,
            double y,
            double z,
            double xSpeed,
            double ySpeed,
            double zSpeed,
            CallbackInfoReturnable<Particle> cir
    ) {
        if (options == null) {
            return;
        }
        Identifier key = BuiltInRegistries.PARTICLE_TYPE.getKey(options.getType());
        String id = key != null ? key.toString() : null;
        if (!NoctoGraphicsConfig.shouldSpawnParticle(id)) {
            cir.setReturnValue(null);
        }
    }
}
