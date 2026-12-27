package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.combat.ShieldLayer;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.event.CombatDefenseEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.core.network.NoctoNetSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ядровый движок многослойных щитов (с приоритетом, таймером и фильтром стихий вместо ванильного Absorption)
 * и полоски Stagger (пробой стойки / оглушение по модели Endfield) с дельта-синхронизацией через NoctoNetSync.
 */
public final class NoctoDefenseEngine {
    private static final Map<UUID, EntityShieldState> SHIELDS = new ConcurrentHashMap<>();
    private static final Map<UUID, EntityStaggerState> STAGGERS = new ConcurrentHashMap<>();

    private NoctoDefenseEngine() {}

    // =========================================================================
    // Многослойные щиты (1-строчный API для контент-модов)
    // =========================================================================

    public static void applyShield(
            ServerLevel level,
            LivingEntity target,
            String layerId,
            double amount,
            int durationTicks,
            int priority
    ) {
        applyShield(level, target, layerId, amount, durationTicks, priority, null, false);
    }

    public static void applyShield(
            ServerLevel level,
            LivingEntity target,
            String layerId,
            double amount,
            int durationTicks,
            int priority,
            NoctoDamageType absorbedType,
            boolean absorbsTrueDamage
    ) {
        if (target == null || !target.isAlive() || layerId == null || layerId.isBlank() || amount <= 0.0) {
            return;
        }
        UUID uuid = target.getUUID();
        EntityShieldState state = SHIELDS.computeIfAbsent(uuid, _ -> new EntityShieldState());
        state.putOrReplace(new ShieldLayer(layerId, amount, durationTicks, priority, absorbedType, absorbsTrueDamage));

        NoctoEventBus.CORE.post(new CombatDefenseEvents.ShieldAppliedEvent(
                uuid, layerId, amount, durationTicks, priority
        ));
        syncDefense(level, target);
    }

    public static void removeShield(ServerLevel level, LivingEntity target, String layerId) {
        if (target == null || layerId == null) {
            return;
        }
        EntityShieldState state = SHIELDS.get(target.getUUID());
        if (state != null && state.remove(layerId)) {
            if (state.isEmpty()) {
                SHIELDS.remove(target.getUUID());
            }
            syncDefense(level, target);
        }
    }

    public static boolean hasShieldLayers(UUID entityUuid) {
        EntityShieldState state = entityUuid == null ? null : SHIELDS.get(entityUuid);
        return state != null && !state.isEmpty();
    }

    public static double getTotalShield(UUID entityUuid) {
        EntityShieldState state = entityUuid == null ? null : SHIELDS.get(entityUuid);
        return state != null ? state.totalAmount() : 0.0;
    }

    public static double getMaxShield(UUID entityUuid) {
        EntityShieldState state = entityUuid == null ? null : SHIELDS.get(entityUuid);
        return state != null ? state.totalMaxAmount() : 0.0;
    }

    /**
     * Поглощает входящий пост-митигационный урон слоями щита по приоритету.
     * Возвращает объём поглощённого урона.
     */
    public static double absorbDamage(
            ServerLevel level,
            LivingEntity victim,
            UUID attackerUuid,
            NoctoDamageType damageType,
            double incomingDamage
    ) {
        if (victim == null || incomingDamage <= 0.0) {
            return 0.0;
        }
        UUID uuid = victim.getUUID();
        EntityShieldState state = SHIELDS.get(uuid);
        if (state == null || state.isEmpty()) {
            return 0.0;
        }

        List<String> broken = new ArrayList<>();
        double absorbed = state.absorb(damageType, incomingDamage, broken);
        if (state.isEmpty()) {
            SHIELDS.remove(uuid);
        }

        for (String layerId : broken) {
            NoctoEventBus.CORE.post(new CombatDefenseEvents.ShieldBrokenEvent(
                    uuid, attackerUuid, layerId, false
            ));
        }

        if (absorbed > 0.0) {
            syncDefense(level, victim);
        }
        return absorbed;
    }

    // =========================================================================
    // Полоска Stagger (пробой стойки по модели Endfield)
    // =========================================================================

    public static void configureStagger(
            LivingEntity entity,
            double maxStagger,
            int stunDurationTicks,
            double staggeredDamageMultiplier
    ) {
        if (entity == null || maxStagger <= 0.0) {
            return;
        }
        EntityStaggerState state = STAGGERS.computeIfAbsent(entity.getUUID(), _ -> new EntityStaggerState());
        synchronized (state) {
            state.maxStagger = maxStagger;
            state.stunDurationTicks = Math.max(10, stunDurationTicks);
            state.staggeredDamageMultiplier = Math.max(1.0, staggeredDamageMultiplier);
            state.currentStagger = Math.min(state.currentStagger, state.maxStagger);
        }
    }

    /**
     * Наносит урон по полоске Stagger цели. При достижении 100% мгновенно вызывает пробой стойки (Stagger Break).
     * Во время активного Staggered новая шкала не копится до восстановления.
     */
    public static boolean addStagger(
            ServerLevel level,
            LivingEntity attacker,
            LivingEntity target,
            double staggerAmount
    ) {
        if (target == null || !target.isAlive() || staggerAmount <= 0.0) {
            return false;
        }
        UUID victimUuid = target.getUUID();
        UUID attackerUuid = attacker != null ? attacker.getUUID() : null;
        EntityStaggerState state = STAGGERS.computeIfAbsent(victimUuid, _ -> new EntityStaggerState());

        boolean triggeredBreak = false;
        double maxSnap;
        int stunSnap;
        double multSnap;

        synchronized (state) {
            var staggerFormula = com.noctolisium.noctofabric.api.combat.formula.NoctoCombatFormulas.staggerFormula();
            double gain = staggerFormula.computeStaggerGain(staggerAmount, state.currentStagger, state.maxStagger, state.isStaggered());
            if (gain <= 0.0) {
                return false;
            }
            state.ticksSinceLastHit = 0;
            state.currentStagger = Math.min(state.maxStagger, state.currentStagger + gain);
            if (state.currentStagger >= state.maxStagger - 1e-6) {
                state.staggeredTicksLeft = staggerFormula.computeBreakDurationTicks(state.maxStagger);
                triggeredBreak = true;
            }
            maxSnap = state.maxStagger;
            stunSnap = state.staggeredTicksLeft;
            multSnap = staggerFormula.computeVulnerabilityMultiplier(NoctoDamageType.PHYSICAL);
        }

        syncDefense(level, target);

        if (triggeredBreak) {
            NoctoEventBus.CORE.post(new CombatDefenseEvents.StaggerBrokenEvent(
                    victimUuid, attackerUuid, maxSnap, stunSnap, multSnap
            ));
        }
        return triggeredBreak;
    }

    public static boolean isStaggered(UUID entityUuid) {
        EntityStaggerState state = entityUuid == null ? null : STAGGERS.get(entityUuid);
        if (state == null) {
            return false;
        }
        synchronized (state) {
            return state.isStaggered();
        }
    }

    /**
     * Множитель входящего урона по оглушённой цели (1.0 если не в Stagger Break, иначе через StaggerFormula SPI).
     */
    public static double getStaggerDamageMultiplier(UUID entityUuid, NoctoDamageType type) {
        if (entityUuid == null || type == null || type.ignoresAllResistances()) {
            return 1.0;
        }
        EntityStaggerState state = STAGGERS.get(entityUuid);
        if (state == null) {
            return 1.0;
        }
        synchronized (state) {
            if (!state.isStaggered()) {
                return 1.0;
            }
            return com.noctolisium.noctofabric.api.combat.formula.NoctoCombatFormulas
                    .staggerFormula()
                    .computeVulnerabilityMultiplier(type);
        }
    }

    // =========================================================================
    // Тикер сервера (ServerTickEvents.END_LEVEL_TICK)
    // =========================================================================

    public static void tickLevel(ServerLevel level) {
        tickShields(level);
        tickStaggers(level);
    }

    private static void tickShields(ServerLevel level) {
        if (SHIELDS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, EntityShieldState>> it = SHIELDS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, EntityShieldState> entry = it.next();
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null) {
                continue;
            }
            if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                NoctoNetSync.clearDefenseCache(entry.getKey());
                continue;
            }

            EntityShieldState state = entry.getValue();
            List<String> expired = new ArrayList<>();
            boolean changed = state.tick(expired);

            for (String layerId : expired) {
                NoctoEventBus.CORE.post(new CombatDefenseEvents.ShieldBrokenEvent(
                        entry.getKey(), null, layerId, true
                ));
            }
            if (state.isEmpty()) {
                it.remove();
            }
            if (changed) {
                syncDefense(level, living);
            }
        }
    }

    private static void tickStaggers(ServerLevel level) {
        if (STAGGERS.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<UUID, EntityStaggerState>> it = STAGGERS.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, EntityStaggerState> entry = it.next();
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null) {
                continue;
            }
            if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                NoctoNetSync.clearDefenseCache(entry.getKey());
                continue;
            }

            EntityStaggerState state = entry.getValue();
            boolean stunnedNow = false;
            boolean recoveredNow = false;
            boolean changed = false;

            synchronized (state) {
                if (state.staggeredTicksLeft > 0) {
                    stunnedNow = true;
                    state.staggeredTicksLeft--;
                    changed = true;
                    if (state.staggeredTicksLeft <= 0) {
                        state.currentStagger = 0.0;
                        state.ticksSinceLastHit = 0;
                        recoveredNow = true;
                    }
                } else if (state.currentStagger > 0.0) {
                    state.ticksSinceLastHit++;
                    if (state.ticksSinceLastHit >= state.decayDelayTicks) {
                        state.currentStagger = Math.max(0.0, state.currentStagger - state.decayPerTick);
                        changed = true;
                    }
                }
            }

            if (stunnedNow) {
                Vec3 v = living.getDeltaMovement();
                living.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
                ((com.noctolisium.noctofabric.core.mixin.EntityAccessor) living).nocto$markHurt();
            }

            if (recoveredNow) {
                NoctoEventBus.CORE.post(new CombatDefenseEvents.StaggerRecoveredEvent(entry.getKey()));
            }

            if (changed) {
                syncDefense(level, living);
            }
        }
    }

    public static void clearEntity(UUID entityUuid) {
        if (entityUuid != null) {
            SHIELDS.remove(entityUuid);
            STAGGERS.remove(entityUuid);
            NoctoNetSync.clearDefenseCache(entityUuid);
        }
    }

    private static void syncDefense(ServerLevel level, LivingEntity entity) {
        if (level == null || entity == null) {
            return;
        }
        UUID uuid = entity.getUUID();
        EntityShieldState shield = SHIELDS.get(uuid);
        EntityStaggerState stagger = STAGGERS.get(uuid);

        float totalShield = shield != null ? (float) shield.totalAmount() : 0.0f;
        float maxShield = shield != null ? (float) shield.totalMaxAmount() : 0.0f;
        float staggerCur = 0.0f;
        float staggerMax = (float) EntityStaggerState.DEFAULT_MAX_STAGGER;
        boolean staggered = false;
        int staggerTicksLeft = 0;

        if (stagger != null) {
            synchronized (stagger) {
                staggerCur = (float) stagger.currentStagger;
                staggerMax = (float) stagger.maxStagger;
                staggered = stagger.isStaggered();
                staggerTicksLeft = stagger.staggeredTicksLeft;
            }
        }

        NoctoNetSync.syncDefenseDeltaIfChanged(
                level, entity, totalShield, maxShield, staggerCur, staggerMax, staggered, staggerTicksLeft
        );
    }
}
