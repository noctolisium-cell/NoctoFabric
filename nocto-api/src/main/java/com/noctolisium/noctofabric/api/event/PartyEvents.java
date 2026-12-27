package com.noctolisium.noctofabric.api.event;

import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;

import java.util.UUID;

/**
 * События переключения между 4 героями отряда (NoctoPartyEngine).
 * Контент-моды подписываются на PostHeroSwapEvent, чтобы менять модель, оружие, скиллы и пассивки героя.
 */
public final class PartyEvents {
    private PartyEvents() {}

    public static final class PreHeroSwapEvent {
        private final UUID playerUuid;
        private final int fromSlot;
        private final int toSlot;
        private final HeroSlotData fromHero;
        private final HeroSlotData toHero;
        private boolean cancelled = false;

        public PreHeroSwapEvent(UUID playerUuid, int fromSlot, int toSlot, HeroSlotData fromHero, HeroSlotData toHero) {
            this.playerUuid = playerUuid;
            this.fromSlot = fromSlot;
            this.toSlot = toSlot;
            this.fromHero = fromHero;
            this.toHero = toHero;
        }

        public UUID playerUuid() { return playerUuid; }
        public int fromSlot() { return fromSlot; }
        public int toSlot() { return toSlot; }
        public HeroSlotData fromHero() { return fromHero; }
        public HeroSlotData toHero() { return toHero; }
        public boolean isCancelled() { return cancelled; }
        public void setCancelled(boolean cancelled) { this.cancelled = cancelled; }
    }

    public record PostHeroSwapEvent(
            UUID playerUuid,
            int fromSlot,
            int toSlot,
            HeroSlotData fromHero,
            HeroSlotData toHero
    ) {}

    public record PartySyncedClientEvent(PartyState partyState) {}
}
