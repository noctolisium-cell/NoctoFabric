package com.noctolisium.noctofabric.core.damage;

import com.noctolisium.noctofabric.api.combat.EntityCombatStats;
import com.noctolisium.noctofabric.api.config.DefenseMode;
import com.noctolisium.noctofabric.api.config.NoctoCombatConfig;
import com.noctolisium.noctofabric.api.config.NoctoCoreConfig;
import com.noctolisium.noctofabric.api.damage.DamagePacket;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.event.DamageEvents;
import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry;
import com.noctolisium.noctofabric.core.combat.NoctoReactionEngine;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge;
import com.noctolisium.noctofabric.core.nativebridge.NoctoNativeBridge.NativeDamageResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.UUID;

/**
 * Ядровый конвейер урона NoctoDamagePipeline:
 * - поддерживает мгновенное переключение системы брони через NoctoCombatConfig (ATTRIBUTE_ONLY / VANILLA_BRIDGE / HYBRID);
 * - учитывает стоковые статы, артефакты, классовые ветки и дебаффы реакций Endfield;
 * - считает итоговый урон, пробитие, криты и поглощение щитом в Rust (NoctoNativeBridge).
 */
public final class NoctoDamagePipeline {
    private static final ThreadLocal<DamagePacket> ACTIVE_PACKET = new ThreadLocal<>();

    private NoctoDamagePipeline() {}

    public static boolean dealPacket(ServerLevel level, LivingEntity victim, DamageSource source, DamagePacket packet) {
        DamagePacket previous = ACTIVE_PACKET.get();
        ACTIVE_PACKET.set(packet);
        try {
            double totalRaw = 0.0;
            for (DamagePacket.Component comp : packet.components()) {
                totalRaw += comp.rawAmount();
            }
            return victim.hurtServer(level, source, (float) Math.max(0.01, totalRaw));
        } finally {
            if (previous != null) {
                ACTIVE_PACKET.set(previous);
            } else {
                ACTIVE_PACKET.remove();
            }
        }
    }

    public static DamagePacket peekActivePacket() {
        return ACTIVE_PACKET.get();
    }

    public static float processDamage(ServerLevel level, LivingEntity victim, DamageSource source, float vanillaAmount) {
        if (vanillaAmount <= 0.0f) {
            return 0.0f;
        }

        NoctoCoreConfig cfg = NoctoFabricCore.getConfig();
        if (cfg != null && !cfg.enableCoreDamageOverhaul()) {
            return vanillaAmount;
        }

        Entity attackerEntity = source != null
                ? (source.getEntity() != null ? source.getEntity() : source.getDirectEntity())
                : null;
        UUID attackerUuid = attackerEntity != null ? attackerEntity.getUUID() : null;
        UUID victimUuid = victim.getUUID();

        DamagePacket packet = ACTIVE_PACKET.get();
        if (packet == null) {
            NoctoDamageType weaponElem = (attackerEntity instanceof LivingEntity livingAttacker)
                    ? com.noctolisium.noctofabric.core.item.NoctoEquipmentSync.resolveWeaponElement(livingAttacker)
                    : null;
            NoctoDamageType mappedType = weaponElem != null
                    ? weaponElem
                    : ((cfg == null || cfg.remapVanillaDamageTypes())
                        ? VanillaDamageRemapper.remap(source)
                        : NoctoDamageType.PHYSICAL);

            EntityCombatStats attackerStats = NoctoEntityStatsRegistry.get(attackerUuid);
            if (attackerStats != null) {
                double rawWithAtk = Math.max(0.01, vanillaAmount + attackerStats.atk());
                packet = new DamagePacket().add(
                        mappedType,
                        rawWithAtk,
                        attackerStats.armorPenPct(),
                        attackerStats.flatPen(),
                        attackerStats.critChance(),
                        attackerStats.critMultiplier()
                );
            } else {
                packet = new DamagePacket().add(mappedType, vanillaAmount);
            }
        }

        if (com.noctolisium.noctofabric.core.world.NoctoZoneEngine.hasFlagAt(
                level, victim.getX(), victim.getY(), victim.getZ(),
                com.noctolisium.noctofabric.api.world.ZoneFlag.SAFE_ZONE)) {
            return 0.0f;
        }
        if (victim instanceof net.minecraft.world.entity.player.Player
                && attackerEntity instanceof net.minecraft.world.entity.player.Player
                && com.noctolisium.noctofabric.core.world.NoctoZoneEngine.hasFlagAt(
                        level, victim.getX(), victim.getY(), victim.getZ(),
                        com.noctolisium.noctofabric.api.world.ZoneFlag.NO_PVP)) {
            return 0.0f;
        }

        DamageEvents.PreDamageEvent preEvent = NoctoEventBus.CORE.post(
                new DamageEvents.PreDamageEvent(attackerUuid, victimUuid, packet)
        );
        if (preEvent.isCancelled() || packet.components().isEmpty()) {
            return 0.0f;
        }

        DefenseMode mode = NoctoCombatConfig.getDefenseMode();
        EntityCombatStats victimStats = NoctoEntityStatsRegistry.get(victimUuid);
        double vanillaDef = Math.max(0.0, victim.getArmorValue() * 5.0);
        double attrDef = victimStats != null ? victimStats.defense() : 0.0;

        double effectiveDefense = switch (mode) {
            case ATTRIBUTE_ONLY -> attrDef;
            case VANILLA_BRIDGE -> vanillaDef;
            case HYBRID -> vanillaDef + attrDef;
        };

        boolean useMultiLayerShield = com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.hasShieldLayers(victimUuid);
        double vanillaAbsorption = useMultiLayerShield ? 0.0 : Math.max(0.0, victim.getAbsorptionAmount());

        double totalHpDamage = 0.0;
        double totalShieldAbsorbed = 0.0;
        boolean anyCrit = false;
        NoctoDamageType primaryType = packet.components().getFirst().type();

        for (DamagePacket.Component comp : packet.components()) {
            double reactionAmp = NoctoReactionEngine.getIncomingDamageMultiplier(victimUuid, comp.type());
            double staggerAmp = com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.getStaggerDamageMultiplier(victimUuid, comp.type());
            double baseRes = (mode != DefenseMode.VANILLA_BRIDGE && victimStats != null)
                    ? victimStats.resistance(comp.type())
                    : 0.0;
            double totalRes = baseRes + NoctoReactionEngine.getResistanceOffset(victimUuid, comp.type());

            com.noctolisium.noctofabric.api.combat.formula.DamageFormula customFormula =
                    com.noctolisium.noctofabric.api.combat.formula.NoctoCombatFormulas.customDamageFormula();

            double hpDmg;
            double shieldAbs;
            double remainingVanillaShield;
            boolean isCrit;

            if (customFormula != null) {
                var customRes = customFormula.compute(new com.noctolisium.noctofabric.api.combat.formula.DamageFormula.DamageInput(
                        comp.rawAmount(),
                        comp.type(),
                        effectiveDefense,
                        totalRes,
                        comp.armorPenPct(),
                        comp.flatPen(),
                        comp.critChance(),
                        comp.critMultiplier(),
                        useMultiLayerShield ? 0.0 : vanillaAbsorption,
                        reactionAmp,
                        staggerAmp
                ));
                hpDmg = customRes.finalHpDamage();
                shieldAbs = customRes.shieldAbsorbed();
                remainingVanillaShield = customRes.remainingShield();
                isCrit = customRes.crit();
            } else {
                NativeDamageResult res = NoctoNativeBridge.computeDamage(
                        comp.rawAmount() * reactionAmp * staggerAmp,
                        comp.type().nativeId(),
                        effectiveDefense,
                        totalRes,
                        comp.armorPenPct(),
                        comp.flatPen(),
                        comp.critChance(),
                        comp.critMultiplier(),
                        useMultiLayerShield ? 0.0 : vanillaAbsorption
                );
                hpDmg = res.finalHpDamage();
                shieldAbs = res.shieldAbsorbed();
                remainingVanillaShield = res.remainingShield();
                isCrit = res.crit();
            }

            if (useMultiLayerShield && hpDmg > 0.0) {
                double layerAbs = com.noctolisium.noctofabric.core.combat.NoctoDefenseEngine.absorbDamage(
                        level, victim, attackerUuid, comp.type(), hpDmg
                );
                shieldAbs += layerAbs;
                hpDmg = Math.max(0.0, hpDmg - layerAbs);
            } else {
                vanillaAbsorption = remainingVanillaShield;
            }

            totalHpDamage += hpDmg;
            totalShieldAbsorbed += shieldAbs;
            if (isCrit) {
                anyCrit = true;
            }
        }

        if (!useMultiLayerShield && totalShieldAbsorbed > 0.0) {
            victim.setAbsorptionAmount((float) Math.max(0.0, vanillaAbsorption));
        }

        NoctoEventBus.CORE.post(new DamageEvents.PostDamageEvent(
                attackerUuid,
                victimUuid,
                primaryType,
                totalHpDamage,
                totalShieldAbsorbed,
                anyCrit
        ));

        com.noctolisium.noctofabric.core.network.NoctoNetSync.broadcastDamageNumber(
                level,
                victim,
                primaryType,
                totalHpDamage,
                totalShieldAbsorbed,
                anyCrit
        );

        return (float) Math.max(0.0, totalHpDamage);
    }
}
