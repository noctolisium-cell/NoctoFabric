package com.noctolisium.noctofabric.core.skill;

import com.noctolisium.noctofabric.api.event.NoctoEventBus;
import com.noctolisium.noctofabric.api.event.SkillTreeEvents;
import com.noctolisium.noctofabric.api.skill.ComputedStatProfile;
import com.noctolisium.noctofabric.api.skill.SkillNode;
import com.noctolisium.noctofabric.api.skill.SkillTreeDefinition;
import com.noctolisium.noctofabric.api.skill.StatModifier;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Менеджер индивидуальных классовых веток прокачки игроков:
 * - валидация DAG-графа при регистрации ветки;
 * - потокобезопасный кэш профилей в памяти + асинхронное сохранение в NoctoStorageProvider;
 * - проверка пререквизитов, взаимоисключающих веток и баланса очков;
 * - мгновенный пересчёт статов и транзакционный сброс (респек) ветки.
 */
public final class SkillTreeManager {

    public enum UpgradeStatus {
        SUCCESS,
        TREE_NOT_FOUND,
        NODE_NOT_FOUND,
        MAX_RANK_REACHED,
        PREREQUISITE_MISSING,
        MUTUALLY_EXCLUSIVE_CONFLICT,
        INSUFFICIENT_POINTS
    }

    public record UpgradeResult(
            UpgradeStatus status,
            int newRank,
            int remainingPoints,
            ComputedStatProfile updatedStats
    ) {}

    public record ResetResult(
            boolean success,
            int refundedPoints,
            int totalPoints,
            ComputedStatProfile updatedStats
    ) {}

    private record PlayerClassKey(UUID playerUuid, String classId) {}

    private static final class PlayerSkillState {
        final Map<String, Integer> nodeRanks = new HashMap<>();
        int availablePoints;
        ComputedStatProfile cachedStats = ComputedStatProfile.EMPTY;
    }

    private volatile NoctoStorageProvider storage;
    private final Map<String, SkillTreeDefinition> trees = new ConcurrentHashMap<>();
    private final Map<PlayerClassKey, PlayerSkillState> playerStates = new ConcurrentHashMap<>();

    public SkillTreeManager(NoctoStorageProvider storage) {
        this.storage = storage;
    }

    /**
     * Перепривязывает хранилище при смене локального мира (IntegratedServer) и сбрасывает кэш игроков прошлого мира.
     */
    public void rebindStorage(NoctoStorageProvider newStorage) {
        this.storage = newStorage;
        this.playerStates.clear();
    }

    /**
     * Регистрирует классовую ветку после строгой валидации графа (циклы, ссылки, цены).
     */
    public void registerTree(SkillTreeDefinition tree) {
        List<String> errors = tree.validate();
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(
                    "Невалидная классовая ветка '" + tree.classId() + "': " + String.join("; ", errors)
            );
        }
        trees.put(tree.classId(), tree);
    }

    public SkillTreeDefinition getTree(String classId) {
        return trees.get(classId);
    }

    public Map<String, SkillTreeDefinition> getAllTrees() {
        return Collections.unmodifiableMap(trees);
    }

    /**
     * Асинхронно загружает профиль ветки игрока из БД в кэш памяти и сразу пересчитывает статы.
     */
    public CompletableFuture<ComputedStatProfile> loadPlayerProfile(UUID playerUuid, String classId) {
        CompletableFuture<Map<String, Integer>> nodesFuture = storage.loadSkillTree(playerUuid, classId);
        CompletableFuture<Integer> pointsFuture = storage.loadSkillPoints(playerUuid, classId);

        return nodesFuture.thenCombine(pointsFuture, (loadedNodes, loadedPoints) -> {
            PlayerClassKey key = new PlayerClassKey(playerUuid, classId);
            PlayerSkillState state = playerStates.computeIfAbsent(key, _ -> new PlayerSkillState());
            synchronized (state) {
                state.nodeRanks.clear();
                state.nodeRanks.putAll(loadedNodes);
                state.availablePoints = Math.max(0, loadedPoints);
                state.cachedStats = computeStats(trees.get(classId), state.nodeRanks);
                NoctoEventBus.CORE.post(new SkillTreeEvents.StatProfileRecalculatedEvent(playerUuid, classId, state.cachedStats));
                return state.cachedStats;
            }
        });
    }

    /**
     * Выгружает профиль игрока из памяти при выходе с сервера (защита от утечек ОЗУ).
     */
    public void evictPlayer(UUID playerUuid) {
        playerStates.keySet().removeIf(key -> key.playerUuid().equals(playerUuid));
    }

    /**
     * Начисляет очки навыков игроку в указанную классовую ветку.
     */
    public int grantSkillPoints(UUID playerUuid, String classId, int delta) {
        if (delta <= 0) {
            return getAvailablePoints(playerUuid, classId);
        }
        PlayerSkillState state = getOrCreateState(playerUuid, classId);
        int updated;
        synchronized (state) {
            state.availablePoints += delta;
            updated = state.availablePoints;
        }
        storage.saveSkillPoints(playerUuid, classId, updated);
        return updated;
    }

    public int getAvailablePoints(UUID playerUuid, String classId) {
        PlayerSkillState state = playerStates.get(new PlayerClassKey(playerUuid, classId));
        if (state == null) {
            return 0;
        }
        synchronized (state) {
            return state.availablePoints;
        }
    }

    public int getNodeRank(UUID playerUuid, String classId, String nodeId) {
        PlayerSkillState state = playerStates.get(new PlayerClassKey(playerUuid, classId));
        if (state == null) {
            return 0;
        }
        synchronized (state) {
            return state.nodeRanks.getOrDefault(nodeId, 0);
        }
    }

    public ComputedStatProfile getCachedStats(UUID playerUuid, String classId) {
        PlayerSkillState state = playerStates.get(new PlayerClassKey(playerUuid, classId));
        if (state == null) {
            return ComputedStatProfile.EMPTY;
        }
        synchronized (state) {
            return state.cachedStats;
        }
    }

    /**
     * Пытается прокачать узел ветки на +1 ранг с полной проверкой графа, взаимоисключений и очков.
     */
    public UpgradeResult upgradeNode(UUID playerUuid, String classId, String nodeId) {
        SkillTreeDefinition tree = trees.get(classId);
        if (tree == null) {
            return new UpgradeResult(UpgradeStatus.TREE_NOT_FOUND, 0, 0, ComputedStatProfile.EMPTY);
        }

        SkillNode node = tree.getNode(nodeId);
        if (node == null) {
            return new UpgradeResult(UpgradeStatus.NODE_NOT_FOUND, 0, getAvailablePoints(playerUuid, classId), getCachedStats(playerUuid, classId));
        }

        PlayerSkillState state = getOrCreateState(playerUuid, classId);
        int oldRank;
        int newRank;
        int remainingPoints;
        ComputedStatProfile updatedStats;

        synchronized (state) {
            oldRank = state.nodeRanks.getOrDefault(nodeId, 0);
            if (oldRank >= node.maxRank()) {
                return new UpgradeResult(UpgradeStatus.MAX_RANK_REACHED, oldRank, state.availablePoints, state.cachedStats);
            }

            // Проверка пререквизитов
            for (String prereqId : node.prerequisiteNodeIds()) {
                if (state.nodeRanks.getOrDefault(prereqId, 0) < 1) {
                    return new UpgradeResult(UpgradeStatus.PREREQUISITE_MISSING, oldRank, state.availablePoints, state.cachedStats);
                }
            }

            // Проверка взаимоисключающих узлов (двусторонняя)
            for (String exclId : node.mutuallyExclusiveNodeIds()) {
                if (state.nodeRanks.getOrDefault(exclId, 0) > 0) {
                    return new UpgradeResult(UpgradeStatus.MUTUALLY_EXCLUSIVE_CONFLICT, oldRank, state.availablePoints, state.cachedStats);
                }
            }
            for (Map.Entry<String, Integer> entry : state.nodeRanks.entrySet()) {
                if (entry.getValue() > 0) {
                    SkillNode unlocked = tree.getNode(entry.getKey());
                    if (unlocked != null && unlocked.mutuallyExclusiveNodeIds().contains(nodeId)) {
                        return new UpgradeResult(UpgradeStatus.MUTUALLY_EXCLUSIVE_CONFLICT, oldRank, state.availablePoints, state.cachedStats);
                    }
                }
            }

            if (state.availablePoints < node.pointCostPerRank()) {
                return new UpgradeResult(UpgradeStatus.INSUFFICIENT_POINTS, oldRank, state.availablePoints, state.cachedStats);
            }

            newRank = oldRank + 1;
            state.availablePoints -= node.pointCostPerRank();
            remainingPoints = state.availablePoints;
            state.nodeRanks.put(nodeId, newRank);

            updatedStats = computeStats(tree, state.nodeRanks);
            state.cachedStats = updatedStats;
        }

        storage.saveSkillUpgrade(playerUuid, classId, nodeId, newRank, remainingPoints);
        NoctoEventBus.CORE.post(new SkillTreeEvents.SkillNodeUnlockedEvent(
                playerUuid, classId, nodeId, oldRank, newRank, remainingPoints
        ));
        NoctoEventBus.CORE.post(new SkillTreeEvents.StatProfileRecalculatedEvent(
                playerUuid, classId, updatedStats
        ));

        return new UpgradeResult(UpgradeStatus.SUCCESS, newRank, remainingPoints, updatedStats);
    }

    /**
     * Полный сброс (респек) классовой ветки игрока с возвратом всех потраченных очков и пересчётом статов.
     */
    public ResetResult resetTree(UUID playerUuid, String classId) {
        SkillTreeDefinition tree = trees.get(classId);
        if (tree == null) {
            return new ResetResult(false, 0, 0, ComputedStatProfile.EMPTY);
        }

        PlayerSkillState state = getOrCreateState(playerUuid, classId);
        int refunded = 0;
        int totalPoints;
        ComputedStatProfile updatedStats;

        synchronized (state) {
            for (Map.Entry<String, Integer> entry : state.nodeRanks.entrySet()) {
                int rank = entry.getValue();
                if (rank <= 0) {
                    continue;
                }
                SkillNode node = tree.getNode(entry.getKey());
                int cost = node != null ? node.pointCostPerRank() : 1;
                refunded += rank * cost;
            }
            state.nodeRanks.clear();
            state.availablePoints += refunded;
            totalPoints = state.availablePoints;

            updatedStats = computeStats(tree, state.nodeRanks);
            state.cachedStats = updatedStats;
        }

        storage.resetSkillTree(playerUuid, classId, totalPoints);
        NoctoEventBus.CORE.post(new SkillTreeEvents.SkillTreeResetEvent(
                playerUuid, classId, refunded, totalPoints
        ));
        NoctoEventBus.CORE.post(new SkillTreeEvents.StatProfileRecalculatedEvent(
                playerUuid, classId, updatedStats
        ));

        return new ResetResult(true, refunded, totalPoints, updatedStats);
    }

    /**
     * Детерминированный пересчёт итоговых статов по формуле:
     * final = (base + sum(FLAT)) * (1.0 + sum(PERCENT_ADD)) * product(1.0 + PERCENT_MULT)
     */
    public static ComputedStatProfile computeStats(SkillTreeDefinition tree, Map<String, Integer> nodeRanks) {
        if (tree == null) {
            return ComputedStatProfile.EMPTY;
        }

        Map<String, Double> flat = new HashMap<>();
        Map<String, Double> pctAdd = new HashMap<>();
        Map<String, Double> pctMult = new HashMap<>();
        Set<String> keys = new HashSet<>(tree.baseStats().keySet());

        for (Map.Entry<String, Integer> entry : nodeRanks.entrySet()) {
            int rank = entry.getValue();
            if (rank <= 0) {
                continue;
            }
            SkillNode node = tree.getNode(entry.getKey());
            if (node == null) {
                continue;
            }
            for (StatModifier mod : node.modifiers()) {
                keys.add(mod.statKey());
                double totalModValue = mod.valuePerRank() * rank;
                switch (mod.operation()) {
                    case FLAT -> flat.merge(mod.statKey(), totalModValue, Double::sum);
                    case PERCENT_ADD -> pctAdd.merge(mod.statKey(), totalModValue, Double::sum);
                    case PERCENT_MULT -> pctMult.merge(mod.statKey(), 1.0 + totalModValue, (a, b) -> a * b);
                }
            }
        }

        Map<String, Double> result = new HashMap<>(keys.size());
        for (String key : keys) {
            double base = tree.baseStats().getOrDefault(key, 0.0);
            double f = flat.getOrDefault(key, 0.0);
            double pa = pctAdd.getOrDefault(key, 0.0);
            double pm = pctMult.getOrDefault(key, 1.0);
            result.put(key, (base + f) * (1.0 + pa) * pm);
        }

        return new ComputedStatProfile(result);
    }

    private PlayerSkillState getOrCreateState(UUID playerUuid, String classId) {
        return playerStates.computeIfAbsent(new PlayerClassKey(playerUuid, classId), _ -> {
            PlayerSkillState s = new PlayerSkillState();
            s.cachedStats = computeStats(trees.get(classId), s.nodeRanks);
            return s;
        });
    }
}
