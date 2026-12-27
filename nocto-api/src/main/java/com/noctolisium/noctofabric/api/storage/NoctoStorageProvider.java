package com.noctolisium.noctofabric.api.storage;

import com.noctolisium.noctofabric.api.party.PartyState;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Универсальный интерфейс хранения данных (SPI) для публичного ядра NoctoFabric.
 * Позволяет без изменения кода ядра переключаться между встроенным SQLite (одиночка/малый сервер),
 * PostgreSQL/Supabase (крупный проект/сеть) и кастомными провайдерами сторонних модов.
 */
public interface NoctoStorageProvider {
    String providerId();

    void initialize();

    void shutdown();

    /**
     * Загружает ранги прокачанных узлов классовой ветки игрока (nodeId -> rank).
     */
    CompletableFuture<Map<String, Integer>> loadSkillTree(UUID playerUuid, String classId);

    /**
     * Загружает количество доступных очков навыков игрока в указанной классовой ветке.
     */
    CompletableFuture<Integer> loadSkillPoints(UUID playerUuid, String classId);

    /**
     * Асинхронно и транзакционно сохраняет ранг узла и остаток очков навыков.
     */
    CompletableFuture<Void> saveSkillUpgrade(UUID playerUuid, String classId, String nodeId, int newRank, int remainingPoints);

    /**
     * Асинхронно сохраняет баланс очков навыков игрока (например, при повышении уровня класса).
     */
    CompletableFuture<Void> saveSkillPoints(UUID playerUuid, String classId, int availablePoints);

    /**
     * Транзакционно сбрасывает всю ветку класса игрока и записывает обновлённый баланс очков.
     */
    CompletableFuture<Void> resetSkillTree(UUID playerUuid, String classId, int totalPointsAfterReset);

    /**
     * Состояние гаранта (pity) игрока на конкретном типе баннера.
     */
    record GachaPityState(int pity5, int pity4, boolean guaranteed5) {}

    CompletableFuture<GachaPityState> loadGachaPity(UUID playerUuid, String bannerPoolId);

    CompletableFuture<Void> saveGachaPity(UUID playerUuid, String bannerPoolId, GachaPityState state);

    /**
     * Асинхронно загружает состав отряда игрока из 4 героев и индекс активного слота.
     */
    default CompletableFuture<PartyState> loadPartyState(UUID playerUuid) {
        return CompletableFuture.completedFuture(new PartyState());
    }

    /**
     * Асинхронно и транзакционно сохраняет состав отряда игрока из 4 героев и активный слот.
     */
    default CompletableFuture<Void> savePartyState(UUID playerUuid, PartyState state) {
        return CompletableFuture.completedFuture(null);
    }
}
