package com.noctolisium.noctofabric.core.world;

import com.noctolisium.noctofabric.api.config.NoctoMovementConfig;
import com.noctolisium.noctofabric.core.item.NoctoDataComponents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * Умный серверный страж движения NoctoMovementGuard:
 * 1. Защищает от ложных откатов/киков "moved too quickly" при рывках, крюках, высоком movement_speed и NoctoFastTeleport.
 * 2. Автоматически проверяет сущность/игрока на наличие предметов, дающих полёт/глайд
 *    (DataComponents.GLIDER, noctofabric:flight_grant, экипировка/инвентарь, эффекты левитации/парения и кастомные предикаты модов),
 *    предотвращая случайные кики "Flying is not enabled on this server".
 */
public final class NoctoMovementGuard {
    private static final long NANOS_PER_TICK = 50_000_000L;
    private static final Map<UUID, Long> GRACE_DEADLINES_NANOS = new ConcurrentHashMap<>();
    private static final List<Predicate<ServerPlayer>> CUSTOM_FLIGHT_EXEMPTIONS = new CopyOnWriteArrayList<>();

    private NoctoMovementGuard() {}

    /**
     * Выдаёт игроку временное окно иммунитета от проверок скорости/полёта (для рывков, блинков, телепортов).
     */
    public static void grantGrace(UUID playerUuid, int ticks) {
        if (playerUuid == null || ticks <= 0) {
            return;
        }
        long deadline = System.nanoTime() + ticks * NANOS_PER_TICK;
        GRACE_DEADLINES_NANOS.merge(playerUuid, deadline, Math::max);
    }

    public static void grantDashGrace(ServerPlayer player) {
        if (player != null) {
            grantGrace(player.getUUID(), NoctoMovementConfig.defaultDashGraceTicks());
        }
    }

    /**
     * Позволяет контент-модам (например, с аксессуарами Curios/Trinkets или воздушными скиллами)
     * в 1 строку зарегистрировать дополнительное условие защиты от кика за полёт.
     */
    public static void registerFlightExemption(Predicate<ServerPlayer> predicate) {
        if (predicate != null) {
            CUSTOM_FLIGHT_EXEMPTIONS.add(predicate);
        }
    }

    public static boolean hasActiveGrace(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        Long deadline = GRACE_DEADLINES_NANOS.get(player.getUUID());
        if (deadline == null) {
            return false;
        }
        if (System.nanoTime() <= deadline) {
            return true;
        }
        GRACE_DEADLINES_NANOS.remove(player.getUUID(), deadline);
        return false;
    }

    /**
     * Проверяет, нужно ли пропустить ванильную проверку "moved too quickly" для этого игрока.
     */
    public static boolean shouldBypassMovementCheck(ServerPlayer player) {
        if (player == null || !NoctoMovementConfig.isSmartAntiKickEnabled()) {
            return false;
        }
        if (NoctoMovementConfig.isGlobalBypassEnabled() || hasActiveGrace(player)) {
            return true;
        }
        double speed = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        if (speed > NoctoMovementConfig.highSpeedBypassThreshold()) {
            return true;
        }
        return hasFlightOrGlideProtection(player);
    }

    /**
     * Автопроверка игрока на наличие предметов/эффектов/способностей, дающих полёт, глайд или зависание в воздухе.
     */
    public static boolean hasFlightOrGlideProtection(ServerPlayer player) {
        if (player == null || !NoctoMovementConfig.isSmartFlightAntiKickEnabled()) {
            return false;
        }
        if (NoctoMovementConfig.isGlobalBypassEnabled() || hasActiveGrace(player)) {
            return true;
        }
        if (player.isCreative() || player.isSpectator()
                || player.getAbilities().mayfly
                || player.getAbilities().flying
                || player.isFallFlying()) {
            return true;
        }
        if (player.hasEffect(MobEffects.LEVITATION) || player.hasEffect(MobEffects.SLOW_FALLING)) {
            return true;
        }

        // 1. Проверка всех слотов экипировки (броня, крылья, руки) на GLIDER или noctofabric:flight_grant
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (isFlightGrantingItem(player.getItemBySlot(slot))) {
                return true;
            }
        }

        // 2. Опциональное сканирование инвентаря на предметы с noctofabric:flight_grant (артефакты/талисманы полёта)
        if (NoctoMovementConfig.isScanInventoryForFlightItems()) {
            var inv = player.getInventory();
            int size = inv.getContainerSize();
            for (int i = 0; i < size; i++) {
                ItemStack stack = inv.getItem(i);
                if (isFlightGrantingItem(stack)) {
                    return true;
                }
            }
        }

        // 3. Кастомные предикаты от контент-модов (например, слоты артефактов или воздушные ульты)
        for (Predicate<ServerPlayer> predicate : CUSTOM_FLIGHT_EXEMPTIONS) {
            if (predicate.test(player)) {
                return true;
            }
        }

        return false;
    }

    public static boolean isFlightGrantingItem(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.has(DataComponents.GLIDER)) {
            return true;
        }
        if (NoctoDataComponents.FLIGHT_GRANT != null && Boolean.TRUE.equals(stack.get(NoctoDataComponents.FLIGHT_GRANT))) {
            return true;
        }
        return false;
    }

    public static void evict(UUID playerUuid) {
        if (playerUuid != null) {
            GRACE_DEADLINES_NANOS.remove(playerUuid);
        }
    }

    public static void clearAll() {
        GRACE_DEADLINES_NANOS.clear();
    }
}
