package com.noctolisium.noctofabric.core.party;

import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.PartyEvents;
import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;
import com.noctolisium.noctofabric.core.NoctoFabricCore;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Серверно-авторитетный движок отряда из 4 героев (NoctoPartyEngine):
 * - хранит 4 слота героев на игрока (индексы 0..3), сохраняет/восстанавливает HP и энергию при свапе;
 * - контролирует глобальный КД свапа (по умолчанию 20 тиков = 1 сек) и индивидуальные КД слотов;
 * - публикует PreHeroSwapEvent (отменяемый) и PostHeroSwapEvent в NoctoEventBus.CORE,
 *   чтобы контент-моды подменяли модель, оружие, скиллы и пассивки героя;
 * - автоматически сохраняет и загружает состав отряда через NoctoStorageProvider (SQLite / PostgreSQL);
 * - синхронизирует состояние отряда с клиентом через PartySyncS2C.
 */
public final class NoctoPartyEngine {
    public static final int DEFAULT_GLOBAL_SWAP_COOLDOWN_TICKS = 20;
    private static final Map<UUID, PartyState> PARTIES = new ConcurrentHashMap<>();
    private static volatile NoctoStorageProvider storageProvider;

    private NoctoPartyEngine() {}

    public static void bindStorage(NoctoStorageProvider provider) {
        storageProvider = provider;
    }

    public static PartyState getOrCreate(UUID playerUuid) {
        return PARTIES.computeIfAbsent(playerUuid, _ -> new PartyState());
    }

    public static void setHeroSlot(ServerPlayer player, int slotIndex, HeroSlotData hero) {
        if (player == null || slotIndex < 0 || slotIndex >= PartyState.MAX_SLOTS) {
            return;
        }
        PartyState state = getOrCreate(player.getUUID());
        synchronized (state) {
            state.setSlot(slotIndex, hero);
        }
        NoctoPartyNet.sendPartySync(player, state);
        saveAsync(player.getUUID(), state);
    }

    /**
     * Переключает активного героя игрока на целевой слот (0..3).
     * Возвращает true при успешном свапе.
     */
    public static boolean swapToSlot(ServerPlayer player, int targetSlot) {
        if (player == null || !player.isAlive() || targetSlot < 0 || targetSlot >= PartyState.MAX_SLOTS) {
            return false;
        }
        PartyState state = getOrCreate(player.getUUID());
        HeroSlotData fromHero;
        HeroSlotData toHero;
        int fromSlot;

        synchronized (state) {
            fromSlot = state.activeSlotIndex();
            if (fromSlot == targetSlot || state.globalSwapCooldownTicks() > 0) {
                return false;
            }
            toHero = state.getSlot(targetSlot);
            if (toHero.isEmpty() || !toHero.alive() || toHero.swapCooldownTicks() > 0) {
                return false;
            }
            fromHero = state.getSlot(fromSlot);
            if (!fromHero.isEmpty()) {
                fromHero = fromHero.withHp(player.getHealth());
                state.setSlot(fromSlot, fromHero);
            }
        }

        PartyEvents.PreHeroSwapEvent pre = NoctoEventBus.CORE.post(
                new PartyEvents.PreHeroSwapEvent(player.getUUID(), fromSlot, targetSlot, fromHero, toHero)
        );
        if (pre.isCancelled()) {
            return false;
        }

        synchronized (state) {
            state.setActiveSlotIndex(targetSlot);
            state.setGlobalSwapCooldownTicks(DEFAULT_GLOBAL_SWAP_COOLDOWN_TICKS);
            if (toHero.currentHp() > 0f) {
                player.setHealth(Math.min(player.getMaxHealth(), toHero.currentHp()));
            }
        }

        NoctoEventBus.CORE.post(new PartyEvents.PostHeroSwapEvent(
                player.getUUID(), fromSlot, targetSlot, fromHero, toHero
        ));
        NoctoPartyNet.sendPartySync(player, state);
        saveAsync(player.getUUID(), state);
        return true;
    }

    /**
     * Меняет местами два слота в отряде игрока (0..3), сохраняя активность текущего героя
     * и автоматически записывая новый порядок в БД.
     */
    public static boolean reorderSlots(ServerPlayer player, int slotA, int slotB) {
        if (player == null
                || slotA < 0 || slotA >= PartyState.MAX_SLOTS
                || slotB < 0 || slotB >= PartyState.MAX_SLOTS
                || slotA == slotB) {
            return false;
        }
        PartyState state = getOrCreate(player.getUUID());
        synchronized (state) {
            HeroSlotData a = state.getSlot(slotA);
            HeroSlotData b = state.getSlot(slotB);
            state.setSlot(slotA, b.withSlotIndex(slotA));
            state.setSlot(slotB, a.withSlotIndex(slotB));
            if (state.activeSlotIndex() == slotA) {
                state.setActiveSlotIndex(slotB);
            } else if (state.activeSlotIndex() == slotB) {
                state.setActiveSlotIndex(slotA);
            }
        }
        NoctoPartyNet.sendPartySync(player, state);
        saveAsync(player.getUUID(), state);
        return true;
    }

    public static void tickLevel(ServerLevel level) {
        if (level == null || PARTIES.isEmpty()) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            PartyState state = PARTIES.get(player.getUUID());
            if (state == null) {
                continue;
            }
            boolean changed = false;
            synchronized (state) {
                if (state.globalSwapCooldownTicks() > 0) {
                    state.setGlobalSwapCooldownTicks(state.globalSwapCooldownTicks() - 1);
                    if (state.globalSwapCooldownTicks() == 0) {
                        changed = true;
                    }
                }
                for (int i = 0; i < PartyState.MAX_SLOTS; i++) {
                    HeroSlotData s = state.getSlot(i);
                    if (!s.isEmpty() && s.swapCooldownTicks() > 0) {
                        HeroSlotData next = s.withCooldown(s.swapCooldownTicks() - 1);
                        state.setSlot(i, next);
                        if (next.swapCooldownTicks() == 0) {
                            changed = true;
                        }
                    }
                }
            }
            if (changed) {
                NoctoPartyNet.sendPartySync(player, state);
            }
        }
    }

    /**
     * Асинхронно загружает отряд игрока из БД при входе и синхронизирует его с клиентом.
     */
    public static void loadAndSyncOnJoin(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        NoctoStorageProvider storage = storageProvider;
        if (storage == null) {
            PartyState state = getOrCreate(uuid);
            NoctoPartyNet.sendPartySync(player, state);
            return;
        }

        MinecraftServer server = player.level().getServer();
        storage.loadPartyState(uuid).whenComplete((loaded, err) -> {
            if (err != null) {
                NoctoFabricCore.LOGGER.error("Не удалось загрузить отряд игрока {} из БД: {}", uuid, err.getMessage());
            }
            PartyState resolved = (loaded != null) ? loaded : new PartyState();
            Runnable apply = () -> {
                if (player.hasDisconnected()) {
                    return;
                }
                PARTIES.put(uuid, resolved);
                NoctoPartyNet.sendPartySync(player, resolved);
            };
            if (server != null) {
                server.execute(apply);
            } else {
                apply.run();
            }
        });
    }

    public static void syncOnJoin(ServerPlayer player) {
        loadAndSyncOnJoin(player);
    }

    /**
     * Фиксирует актуальное HP активного героя, сохраняет отряд в БД и очищает кэш игрока при выходе.
     */
    public static void saveAndEvictPlayer(ServerPlayer player) {
        if (player == null) {
            return;
        }
        UUID uuid = player.getUUID();
        PartyState state = PARTIES.remove(uuid);
        if (state == null) {
            return;
        }
        synchronized (state) {
            int activeIdx = state.activeSlotIndex();
            HeroSlotData active = state.getSlot(activeIdx);
            if (!active.isEmpty()) {
                state.setSlot(activeIdx, active.withHp(player.getHealth()));
            }
        }
        saveAsync(uuid, state);
    }

    public static void evictPlayer(UUID playerUuid) {
        if (playerUuid != null) {
            PARTIES.remove(playerUuid);
        }
    }

    /**
     * Сохраняет все активные отряды перед остановкой сервера (с ограничением ожидания 5 сек) и очищает кэш.
     */
    public static void saveAllAndClear() {
        NoctoStorageProvider storage = storageProvider;
        if (storage != null && !PARTIES.isEmpty()) {
            List<CompletableFuture<Void>> futures = new ArrayList<>(PARTIES.size());
            for (Map.Entry<UUID, PartyState> entry : PARTIES.entrySet()) {
                futures.add(saveAsync(entry.getKey(), entry.getValue()));
            }
            try {
                CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).get(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                NoctoFabricCore.LOGGER.warn("Таймаут/ошибка финального сохранения отрядов при остановке сервера: {}", e.getMessage());
            }
        }
        PARTIES.clear();
    }

    public static void clearAll() {
        PARTIES.clear();
    }

    private static CompletableFuture<Void> saveAsync(UUID playerUuid, PartyState state) {
        NoctoStorageProvider storage = storageProvider;
        if (storage == null || playerUuid == null || state == null) {
            return CompletableFuture.completedFuture(null);
        }
        return storage.savePartyState(playerUuid, state).exceptionally(err -> {
            NoctoFabricCore.LOGGER.error("Ошибка сохранения отряда игрока {} в БД: {}", playerUuid, err.getMessage());
            return null;
        });
    }
}
