package com.noctolisium.noctofabric.core.mixin;

import com.noctolisium.noctofabric.api.config.NoctoEntityActivationConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Enemy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Entity Activation Range (EAR): снижает частоту AI/pathfinding у далёких мобов на больших RPG-картах,
 * сохраняя полный иммунитет для боссов, мобов в бою и именных NPC.
 * Использует кеш EntityType -> Boolean вместо выделения строк на каждый тик моба.
 */
@Mixin(Mob.class)
public abstract class EntityActivationRangeMixin {
    @Unique
    private static final ConcurrentHashMap<EntityType<?>, Boolean> NOCTO_IMMUNE_TYPE_CACHE = new ConcurrentHashMap<>();

    @Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true, require = 0)
    private void noctofabric$throttleDistantAi(CallbackInfo ci) {
        if (!NoctoEntityActivationConfig.isEnabled()) {
            return;
        }
        Mob self = (Mob) (Object) this;
        if (!(self.level() instanceof ServerLevel level)) {
            return;
        }
        // Иммунитет: боссы по HP, мобы в бою, именные NPC и явный белый список
        if (self.getMaxHealth() >= NoctoEntityActivationConfig.bossHpImmunityThreshold()
                || self.getLastHurtByMob() != null
                || self.getTarget() != null
                || self.hasCustomName()) {
            return;
        }
        EntityType<?> entityType = self.getType();
        Boolean immune = NOCTO_IMMUNE_TYPE_CACHE.get(entityType);
        if (immune == null) {
            String entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entityType).toString();
            immune = NoctoEntityActivationConfig.isImmuneEntity(entityId);
            NOCTO_IMMUNE_TYPE_CACHE.put(entityType, immune);
        }
        if (immune) {
            return;
        }

        double range = (self instanceof Enemy)
                ? NoctoEntityActivationConfig.monsterRange()
                : (self instanceof Animal ? NoctoEntityActivationConfig.animalRange() : NoctoEntityActivationConfig.miscRange());
        double rangeSq = range * range;

        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(self) <= rangeSq) {
                return;
            }
        }

        // Wake-up-inactive: вне радиуса AI тикает 1 раз в N тиков вместо полной заморозки
        int interval = NoctoEntityActivationConfig.inactiveTickInterval();
        if (((self.tickCount + self.getId()) % interval) != 0) {
            ci.cancel();
        }
    }
}
