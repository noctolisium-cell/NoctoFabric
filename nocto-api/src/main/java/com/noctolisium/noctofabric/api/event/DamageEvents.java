package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.damage.DamagePacket;
import com.noctolisium.noctofabric.api.damage.NoctoDamageType;

import java.util.UUID;

/**
 * События ядрового конвейера урона NoctoDamagePipeline для NoctoEventBus.CORE.
 */
public final class DamageEvents {
    private DamageEvents() {}

    /**
     * Вызывается ДО расчёта урона в Rust-движке.
     * Подписчики (скиллы, артефакты, сторонние моды) могут добавлять компоненты в packet или отменить удар.
     */
    public static final class PreDamageEvent {
        private final UUID attackerUuid;
        private final UUID victimUuid;
        private final DamagePacket packet;
        private boolean cancelled = false;

        public PreDamageEvent(UUID attackerUuid, UUID victimUuid, DamagePacket packet) {
            this.attackerUuid = attackerUuid;
            this.victimUuid = victimUuid;
            this.packet = packet;
        }

        public UUID attackerUuid() {
            return attackerUuid;
        }

        public UUID victimUuid() {
            return victimUuid;
        }

        public DamagePacket packet() {
            return packet;
        }

        public boolean isCancelled() {
            return cancelled;
        }

        public void setCancelled(boolean cancelled) {
            this.cancelled = cancelled;
        }
    }

    /**
     * Вызывается ПОСЛЕ расчёта урона в Rust-движке (перед списанием HP).
     */
    public record PostDamageEvent(
            UUID attackerUuid,
            UUID victimUuid,
            NoctoDamageType primaryType,
            double finalHpDamage,
            double shieldAbsorbed,
            boolean wasCrit
    ) {}
}
