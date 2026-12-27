package com.noctolisium.noctofabric.core.combat;

import com.noctolisium.noctofabric.api.combat.CombatReactionType;
import com.noctolisium.noctofabric.api.combat.PhysicalStatusKind;
import com.noctolisium.noctofabric.api.damage.DamagePacket;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.ReactionEvents;
import com.noctolisium.noctofabric.core.damage.NoctoDamagePipeline;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Ядровый движок статусов и элементальных реакций по модели Arknights: Endfield.
 * Контент-моды вызывают всю механику одной строкой:
 *   NoctoReactionEngine.applyArtsInfliction(level, attacker, target, NoctoDamageType.HEAT, basePower);
 *   NoctoReactionEngine.applyPhysicalStatus(level, attacker, target, PhysicalStatusKind.CRUSH, basePower);
 */
public final class NoctoReactionEngine {
    private static final int MAX_STACKS = 4;
    private static final int INFLICTION_DURATION_TICKS = 200;     // 10 сек
    private static final int VULNERABLE_DURATION_TICKS = 200;     // 10 сек
    private static final int COMBUSTION_DURATION_TICKS = 120;     // 6 сек (6 тиков DoT раз в секунду)
    private static final int ELECTRIFICATION_DURATION_TICKS = 160;// 8 сек
    private static final int SOLIDIFICATION_DURATION_TICKS = 80;  // 4 сек заморозки
    private static final int CORROSION_DURATION_TICKS = 160;      // 8 сек
    private static final int BREACH_DURATION_TICKS = 160;         // 8 сек

    private static final Map<UUID, EntityReactionState> STATES = new ConcurrentHashMap<>();

    private NoctoReactionEngine() {}

    /**
     * Накладывает Arts Infliction одной из 4 стихий (HEAT, ELECTRIC, CRYO, NATURE).
     * - Нет статуса -> вешает 1 стак.
     * - Та же стихия -> увеличивает стак (до 4) и запускает Arts Burst.
     * - Другая стихия -> сжигает стаки и запускает Arts Reaction по ПОСЛЕДНЕЙ стихии.
     */
    public static void applyArtsInfliction(
            ServerLevel level,
            LivingEntity attacker,
            LivingEntity target,
            NoctoDamageType element,
            double basePower
    ) {
        if (target == null || !target.isAlive() || element == null || !element.isArts()) {
            return;
        }

        UUID attackerUuid = attacker != null ? attacker.getUUID() : null;
        UUID victimUuid = target.getUUID();
        EntityReactionState state = STATES.computeIfAbsent(victimUuid, _ -> new EntityReactionState());

        CombatReactionType triggeredReaction = null;
        int consumedStacks = 0;
        double reactionDamage = 0.0;
        int newInflictionStacks = 0;

        synchronized (state) {
            if (state.activeArtsElement == null || state.artsTicksLeft <= 0 || state.artsStacks <= 0) {
                // Первое наложение стихии
                state.activeArtsElement = element;
                state.artsStacks = 1;
                state.artsTicksLeft = INFLICTION_DURATION_TICKS;
                newInflictionStacks = 1;
            } else if (state.activeArtsElement == element) {
                // Повторная та же стихия -> стак + Arts Burst
                state.artsStacks = Math.min(MAX_STACKS, state.artsStacks + 1);
                state.artsTicksLeft = INFLICTION_DURATION_TICKS;
                newInflictionStacks = state.artsStacks;

                var reactionTable = com.noctolisium.noctofabric.api.combat.formula.NoctoCombatFormulas.reactionTable();
                triggeredReaction = switch (element) {
                    case HEAT -> CombatReactionType.HEAT_BURST;
                    case ELECTRIC -> CombatReactionType.ELECTRIC_BURST;
                    case CRYO -> CombatReactionType.CRYO_BURST;
                    case NATURE -> CombatReactionType.NATURE_BURST;
                    default -> null;
                };
                if (triggeredReaction != null && !reactionTable.isReactionEnabled(triggeredReaction)) {
                    triggeredReaction = null;
                }
                consumedStacks = state.artsStacks;
                reactionDamage = triggeredReaction != null
                        ? basePower * reactionTable.artsBurstMultiplier(element, state.artsStacks)
                        : 0.0;
            } else {
                // Другая стихия -> сжигаем текущие стаки и запускаем Arts Reaction по новой стихии
                consumedStacks = Math.clamp(state.artsStacks, 1, MAX_STACKS);
                state.activeArtsElement = null;
                state.artsStacks = 0;
                state.artsTicksLeft = 0;

                switch (element) {
                    case HEAT -> {
                        triggeredReaction = CombatReactionType.COMBUSTION;
                        reactionDamage = basePower * (0.90 + 0.25 * consumedStacks);
                        state.combustionTicksLeft = COMBUSTION_DURATION_TICKS;
                        state.combustionTickCounter = 0;
                        state.combustionTickDamage = basePower * (0.28 + 0.10 * consumedStacks);
                        state.combustionAttackerUuid = attackerUuid;
                    }
                    case ELECTRIC -> {
                        triggeredReaction = CombatReactionType.ELECTRIFICATION;
                        reactionDamage = basePower * (0.80 + 0.20 * consumedStacks);
                        state.electrificationTicksLeft = ELECTRIFICATION_DURATION_TICKS;
                        state.electrificationArtsBonusPct = 0.12 + 0.04 * consumedStacks; // 16..28%
                    }
                    case CRYO -> {
                        triggeredReaction = CombatReactionType.SOLIDIFICATION;
                        reactionDamage = basePower * (0.75 + 0.20 * consumedStacks);
                        state.solidificationTicksLeft = SOLIDIFICATION_DURATION_TICKS;
                    }
                    case NATURE -> {
                        triggeredReaction = CombatReactionType.CORROSION;
                        reactionDamage = basePower * (0.70 + 0.15 * consumedStacks);
                        state.corrosionTicksLeft = CORROSION_DURATION_TICKS;
                        state.corrosionTotalDuration = CORROSION_DURATION_TICKS;
                        state.corrosionMaxResShred = 0.08 + 0.04 * consumedStacks; // 12/16/20/24%
                    }
                    default -> {}
                }
            }
        }

        com.noctolisium.noctofabric.core.network.NoctoNetSync.syncReactionDeltaIfChanged(level, target, state);

        if (newInflictionStacks > 0) {
            NoctoEventBus.CORE.post(new ReactionEvents.ArtsInflictionAppliedEvent(
                    attackerUuid, victimUuid, element, newInflictionStacks
            ));
        }

        if (triggeredReaction != null) {
            if (reactionDamage > 0.0) {
                DamagePacket packet = new DamagePacket()
                        .add(element, reactionDamage)
                        .ignoreIFrames(true);
                NoctoDamagePipeline.dealPacket(level, target, buildSource(level, attacker), packet);
            }
            NoctoEventBus.CORE.post(new ReactionEvents.CombatReactionTriggeredEvent(
                    attackerUuid, victimUuid, triggeredReaction, consumedStacks, reactionDamage
            ));
        }
    }

    /**
     * Накладывает физический статус (VULNERABLE, CRUSH, BREACH, LIFT, KNOCK_DOWN).
     * Если цель находится под Solidification — дополнительно срабатывает комбо-реакция SHATTER.
     */
    public static void applyPhysicalStatus(
            ServerLevel level,
            LivingEntity attacker,
            LivingEntity target,
            PhysicalStatusKind kind,
            double basePower
    ) {
        if (target == null || !target.isAlive() || kind == null) {
            return;
        }

        UUID attackerUuid = attacker != null ? attacker.getUUID() : null;
        UUID victimUuid = target.getUUID();
        EntityReactionState state = STATES.computeIfAbsent(victimUuid, _ -> new EntityReactionState());

        boolean triggeredShatter = false;
        double shatterDamage = 0.0;
        int stacksUsed = 0;
        double bonusDamage = 0.0;
        boolean applyLiftVelocity = false;
        boolean applyKnockDown = false;

        synchronized (state) {
            // Проверка комбо Solidification + Physical Status -> Shatter
            if (state.solidificationTicksLeft > 0) {
                state.solidificationTicksLeft = 0;
                triggeredShatter = true;
                shatterDamage = basePower * 2.20;
            }

            switch (kind) {
                case VULNERABLE -> {
                    state.vulnerableStacks = Math.min(MAX_STACKS, state.vulnerableStacks + 1);
                    state.vulnerableTicksLeft = VULNERABLE_DURATION_TICKS;
                    stacksUsed = state.vulnerableStacks;
                }
                case CRUSH -> {
                    if (state.vulnerableStacks <= 0) {
                        state.vulnerableStacks = 1;
                        state.vulnerableTicksLeft = VULNERABLE_DURATION_TICKS;
                        stacksUsed = 1;
                    } else {
                        stacksUsed = Math.clamp(state.vulnerableStacks, 1, MAX_STACKS);
                        state.vulnerableStacks = 0;
                        state.vulnerableTicksLeft = 0;
                        // 100 / 150 / 200 / 250%
                        double mult = 0.50 + 0.50 * stacksUsed;
                        bonusDamage = basePower * mult;
                    }
                }
                case BREACH -> {
                    if (state.vulnerableStacks <= 0) {
                        state.vulnerableStacks = 1;
                        state.vulnerableTicksLeft = VULNERABLE_DURATION_TICKS;
                        stacksUsed = 1;
                    } else {
                        stacksUsed = Math.clamp(state.vulnerableStacks, 1, MAX_STACKS);
                        state.vulnerableStacks = 0;
                        state.vulnerableTicksLeft = 0;
                        // 11 / 14 / 17 / 20% входящего физ. урона
                        state.breachTicksLeft = BREACH_DURATION_TICKS;
                        state.breachPhysicalBonusPct = 0.08 + 0.03 * stacksUsed;
                        bonusDamage = basePower * (0.40 + 0.15 * stacksUsed);
                    }
                }
                case LIFT -> {
                    state.vulnerableStacks = Math.min(MAX_STACKS, state.vulnerableStacks + 1);
                    state.vulnerableTicksLeft = VULNERABLE_DURATION_TICKS;
                    stacksUsed = state.vulnerableStacks;
                    applyLiftVelocity = true;
                }
                case KNOCK_DOWN -> {
                    state.vulnerableStacks = Math.min(MAX_STACKS, state.vulnerableStacks + 1);
                    state.vulnerableTicksLeft = VULNERABLE_DURATION_TICKS;
                    stacksUsed = state.vulnerableStacks;
                    applyKnockDown = true;
                }
            }
        }

        com.noctolisium.noctofabric.core.network.NoctoNetSync.syncReactionDeltaIfChanged(level, target, state);

        DamageSource source = buildSource(level, attacker);

        if (triggeredShatter) {
            DamagePacket shatterPacket = new DamagePacket()
                    .add(NoctoDamageType.PHYSICAL, shatterDamage)
                    .ignoreIFrames(true);
            NoctoDamagePipeline.dealPacket(level, target, source, shatterPacket);
            NoctoEventBus.CORE.post(new ReactionEvents.CombatReactionTriggeredEvent(
                    attackerUuid, victimUuid, CombatReactionType.SHATTER, 1, shatterDamage
            ));
        }

        if (bonusDamage > 0.0) {
            DamagePacket physPacket = new DamagePacket()
                    .add(NoctoDamageType.PHYSICAL, bonusDamage)
                    .ignoreIFrames(true);
            NoctoDamagePipeline.dealPacket(level, target, source, physPacket);
        }

        if (applyLiftVelocity) {
            Vec3 vel = target.getDeltaMovement();
            target.setDeltaMovement(vel.x * 0.5, 0.55, vel.z * 0.5);
            ((com.noctolisium.noctofabric.core.mixin.EntityAccessor) target).nocto$markHurt();
        } else if (applyKnockDown) {
            Vec3 vel = target.getDeltaMovement();
            target.setDeltaMovement(0.0, Math.min(vel.y, -0.25), 0.0);
            ((com.noctolisium.noctofabric.core.mixin.EntityAccessor) target).nocto$markHurt();
        }

        NoctoEventBus.CORE.post(new ReactionEvents.PhysicalStatusTriggeredEvent(
                attackerUuid, victimUuid, kind, stacksUsed, bonusDamage
        ));
    }

    /**
     * Возвращает поправку к сопротивлению цели (например, отрицательную при активной Corrosion).
     * True Damage не зависит от резистов и всегда получает 0.0.
     */
    public static double getResistanceOffset(UUID victimUuid, NoctoDamageType type) {
        if (victimUuid == null || type == null || type.ignoresAllResistances()) {
            return 0.0;
        }
        EntityReactionState state = STATES.get(victimUuid);
        if (state == null) {
            return 0.0;
        }
        synchronized (state) {
            return -state.currentCorrosionResShred();
        }
    }

    /**
     * Возвращает множитель входящего урона от активных дебаффов (Electrification для Arts, Breach для Physical).
     */
    public static double getIncomingDamageMultiplier(UUID victimUuid, NoctoDamageType type) {
        if (victimUuid == null || type == null || type.ignoresAllResistances()) {
            return 1.0;
        }
        EntityReactionState state = STATES.get(victimUuid);
        if (state == null) {
            return 1.0;
        }
        synchronized (state) {
            double mult = 1.0;
            if (type.isArts() && state.electrificationTicksLeft > 0) {
                mult += state.electrificationArtsBonusPct;
            }
            if (type.isPhysical() && state.breachTicksLeft > 0) {
                mult += state.breachPhysicalBonusPct;
            }
            return mult;
        }
    }

    /**
     * Вызывается в ServerTickEvents.END_LEVEL_TICK: тикает DoT Combustion, заморозку Solidification и очищает истёкшие состояния.
     */
    public static void tickLevel(ServerLevel level) {
        if (STATES.isEmpty()) {
            return;
        }

        Iterator<Map.Entry<UUID, EntityReactionState>> it = STATES.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, EntityReactionState> entry = it.next();
            Entity entity = level.getEntity(entry.getKey());
            if (entity == null) {
                // Сущность может быть в другом измерении — не удаляем, если она просто не в этом level
                continue;
            }
            if (!(entity instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                com.noctolisium.noctofabric.core.network.NoctoNetSync.clearReactionCache(entry.getKey());
                continue;
            }

            EntityReactionState state = entry.getValue();
            boolean dealCombustionTick = false;
            double combustionDmg = 0.0;
            UUID combustionAttacker = null;
            boolean frozen = false;
            boolean removeNow;

            synchronized (state) {
                if (state.artsTicksLeft > 0) {
                    if (--state.artsTicksLeft <= 0) {
                        state.activeArtsElement = null;
                        state.artsStacks = 0;
                    }
                }
                if (state.vulnerableTicksLeft > 0) {
                    if (--state.vulnerableTicksLeft <= 0) {
                        state.vulnerableStacks = 0;
                    }
                }
                if (state.combustionTicksLeft > 0) {
                    state.combustionTicksLeft--;
                    state.combustionTickCounter++;
                    if (state.combustionTickCounter >= 20) {
                        state.combustionTickCounter = 0;
                        dealCombustionTick = true;
                        combustionDmg = state.combustionTickDamage;
                        combustionAttacker = state.combustionAttackerUuid;
                    }
                }
                if (state.electrificationTicksLeft > 0) {
                    if (--state.electrificationTicksLeft <= 0) {
                        state.electrificationArtsBonusPct = 0.0;
                    }
                }
                if (state.solidificationTicksLeft > 0) {
                    state.solidificationTicksLeft--;
                    frozen = true;
                }
                if (state.corrosionTicksLeft > 0) {
                    if (--state.corrosionTicksLeft <= 0) {
                        state.corrosionMaxResShred = 0.0;
                        state.corrosionTotalDuration = 0;
                    }
                }
                if (state.breachTicksLeft > 0) {
                    if (--state.breachTicksLeft <= 0) {
                        state.breachPhysicalBonusPct = 0.0;
                    }
                }
                removeNow = state.isEmpty();
            }

            if (frozen) {
                Vec3 v = living.getDeltaMovement();
                living.setDeltaMovement(0.0, Math.min(v.y, 0.0), 0.0);
                ((com.noctolisium.noctofabric.core.mixin.EntityAccessor) living).nocto$markHurt();
            }

            if (dealCombustionTick && combustionDmg > 0.0) {
                LivingEntity attacker = null;
                if (combustionAttacker != null) {
                    Entity found = level.getEntity(combustionAttacker);
                    if (found instanceof LivingEntity le) {
                        attacker = le;
                    }
                }
                DamagePacket dot = new DamagePacket()
                        .add(NoctoDamageType.HEAT, combustionDmg)
                        .ignoreIFrames(true);
                NoctoDamagePipeline.dealPacket(level, living, buildSource(level, attacker), dot);
            }

            com.noctolisium.noctofabric.core.network.NoctoNetSync.syncReactionDeltaIfChanged(level, living, state);

            if (removeNow) {
                it.remove();
            }
        }
    }

    public static void clearEntity(UUID entityUuid) {
        STATES.remove(entityUuid);
        com.noctolisium.noctofabric.core.network.NoctoNetSync.clearReactionCache(entityUuid);
    }

    private static DamageSource buildSource(ServerLevel level, LivingEntity attacker) {
        if (attacker instanceof net.minecraft.world.entity.player.Player player) {
            return level.damageSources().playerAttack(player);
        }
        if (attacker != null) {
            return level.damageSources().mobAttack(attacker);
        }
        return level.damageSources().magic();
    }
}
