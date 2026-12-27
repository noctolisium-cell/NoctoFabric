package com.noctolisium.noctofabric.core.item;

import com.noctolisium.noctofabric.api.combat.EntityCombatStats;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;
import com.noctolisium.noctofabric.api.item.ItemCombatStatsData;
import com.noctolisium.noctofabric.api.skill.StatModifier;
import com.noctolisium.noctofabric.core.combat.NoctoEntityStatsRegistry;
import com.noctolisium.noctofabric.core.network.NoctoNetSync;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Автоматический сборщик боевых статов из нативных DataComponentType (noctofabric:combat_stats)
 * со всех слотов экипировки сущности (броня, основная и вторая рука, слот тела).
 * Использует быстрый хэш экипировки, чтобы не пересчитывать статы впустую на каждом тике.
 */
public final class NoctoEquipmentSync {
    private static final String EQUIPMENT_SOURCE_ID = "nocto:equipment_components";
    private static final Map<UUID, Integer> LAST_EQUIP_HASH = new ConcurrentHashMap<>();

    private NoctoEquipmentSync() {}

    /**
     * Вызывается периодически для игроков на сервере (раз в 5 тиков) или вручную модом.
     */
    public static void tickLevelPlayers(ServerLevel level) {
        if (level == null || NoctoDataComponents.COMBAT_STATS == null) {
            return;
        }
        if ((level.getGameTime() % 5L) != 0L) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            syncEntityEquipment(player, false);
        }
    }

    /**
     * Пересчитывает статы экипировки сущности, если состав компонентов изменился (или force = true).
     */
    public static void syncEntityEquipment(LivingEntity entity, boolean force) {
        if (entity == null || NoctoDataComponents.COMBAT_STATS == null) {
            return;
        }
        int hash = 1;
        boolean anyStats = false;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                ItemCombatStatsData data = stack.get(NoctoDataComponents.COMBAT_STATS);
                if (data != null && !data.isEmpty()) {
                    anyStats = true;
                    hash = 31 * hash + slot.ordinal();
                    hash = 31 * hash + data.hashCode();
                }
            }
        }

        UUID uuid = entity.getUUID();
        Integer prev = LAST_EQUIP_HASH.get(uuid);
        if (!force && prev != null && prev == hash) {
            return;
        }
        LAST_EQUIP_HASH.put(uuid, hash);

        if (!anyStats) {
            EntityCombatStats existing = NoctoEntityStatsRegistry.get(uuid);
            if (existing != null) {
                existing.setSourceModifiers(EQUIPMENT_SOURCE_ID, List.of());
                if (entity instanceof ServerPlayer sp) {
                    NoctoNetSync.syncPlayerStats(sp, false);
                }
            }
            return;
        }

        List<StatModifier> mods = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = entity.getItemBySlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            ItemCombatStatsData data = stack.get(NoctoDataComponents.COMBAT_STATS);
            if (data == null || data.isEmpty()) {
                continue;
            }
            for (Map.Entry<String, Double> e : data.flatStats().entrySet()) {
                mods.add(new StatModifier(e.getKey(), StatModifier.Operation.FLAT, e.getValue()));
            }
            for (Map.Entry<String, Double> e : data.percentStats().entrySet()) {
                mods.add(new StatModifier(e.getKey(), StatModifier.Operation.PERCENT_ADD, e.getValue()));
            }
        }

        NoctoEntityStatsRegistry.getOrCreate(uuid).setSourceModifiers(EQUIPMENT_SOURCE_ID, mods);
        if (entity instanceof ServerPlayer sp) {
            NoctoNetSync.syncPlayerStats(sp, false);
        }
    }

    /**
     * Определяет стихию оружия в основной руке атакующего через компонент noctofabric:damage_element.
     */
    public static NoctoDamageType resolveWeaponElement(LivingEntity attacker) {
        if (attacker == null || NoctoDataComponents.DAMAGE_ELEMENT == null) {
            return null;
        }
        ItemStack mainHand = attacker.getMainHandItem();
        if (mainHand.isEmpty()) {
            return null;
        }
        return mainHand.get(NoctoDataComponents.DAMAGE_ELEMENT);
    }

    public static void evict(UUID entityUuid) {
        if (entityUuid != null) {
            LAST_EQUIP_HASH.remove(entityUuid);
        }
    }

    public static void clearAll() {
        LAST_EQUIP_HASH.clear();
    }
}
