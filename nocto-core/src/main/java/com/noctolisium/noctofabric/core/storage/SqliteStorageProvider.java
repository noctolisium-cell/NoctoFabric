package com.noctolisium.noctofabric.core.storage;

import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Базовый встроенный SQLite-провайдер для NoctoStorageProvider.
 * Работает из коробки в одиночной игре и на малых/средних серверах без внешней БД.
 * Все запросы выполняются асинхронно в выделенном однопоточном пуле (WAL-режим),
 * не блокируя 20 TPS тик Minecraft и исключая ошибки SQLITE_BUSY.
 */
public final class SqliteStorageProvider implements NoctoStorageProvider {
    private final Path dbPath;
    private final ExecutorService dbExecutor;
    private Connection connection;

    public SqliteStorageProvider(Path dbPath) {
        this.dbPath = dbPath;
        this.dbExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "NoctoFabric-SQLite-IO");
            t.setDaemon(true);
            return t;
        });
    }

    @Override
    public String providerId() {
        return "sqlite";
    }

    @Override
    public void initialize() {
        CompletableFuture.runAsync(() -> {
            try {
                Path parent = dbPath.getParent();
                if (parent != null) {
                    Files.createDirectories(parent);
                }
                Class.forName("org.sqlite.JDBC");
                connection = DriverManager.getConnection("jdbc:sqlite:" + dbPath.toAbsolutePath());

                try (Statement st = connection.createStatement()) {
                    st.execute("PRAGMA journal_mode=WAL;");
                    st.execute("PRAGMA synchronous=NORMAL;");
                    st.execute("PRAGMA busy_timeout=5000;");
                    st.execute("PRAGMA foreign_keys=ON;");

                    st.execute("""
                            CREATE TABLE IF NOT EXISTS nocto_skill_nodes (
                                player_uuid TEXT NOT NULL,
                                class_id    TEXT NOT NULL,
                                node_id     TEXT NOT NULL,
                                rank        INTEGER NOT NULL,
                                updated_at  INTEGER NOT NULL,
                                PRIMARY KEY (player_uuid, class_id, node_id)
                            );
                            """);

                    st.execute("""
                            CREATE TABLE IF NOT EXISTS nocto_skill_points (
                                player_uuid      TEXT NOT NULL,
                                class_id         TEXT NOT NULL,
                                available_points INTEGER NOT NULL,
                                updated_at       INTEGER NOT NULL,
                                PRIMARY KEY (player_uuid, class_id)
                            );
                            """);

                    st.execute("""
                            CREATE TABLE IF NOT EXISTS nocto_gacha_pity (
                                player_uuid  TEXT NOT NULL,
                                banner_pool  TEXT NOT NULL,
                                pity_5       INTEGER NOT NULL,
                                pity_4       INTEGER NOT NULL,
                                guaranteed_5 INTEGER NOT NULL,
                                updated_at   INTEGER NOT NULL,
                                PRIMARY KEY (player_uuid, banner_pool)
                            );
                            """);

                    st.execute("""
                            CREATE TABLE IF NOT EXISTS nocto_party_meta (
                                player_uuid TEXT NOT NULL PRIMARY KEY,
                                active_slot INTEGER NOT NULL,
                                updated_at  INTEGER NOT NULL
                            );
                            """);

                    st.execute("""
                            CREATE TABLE IF NOT EXISTS nocto_party_slots (
                                player_uuid  TEXT NOT NULL,
                                slot_index   INTEGER NOT NULL,
                                hero_id      TEXT NOT NULL,
                                display_name TEXT NOT NULL,
                                class_id     TEXT NOT NULL,
                                current_hp   REAL NOT NULL,
                                max_hp       REAL NOT NULL,
                                energy       REAL NOT NULL,
                                max_energy   REAL NOT NULL,
                                alive        INTEGER NOT NULL,
                                updated_at   INTEGER NOT NULL,
                                PRIMARY KEY (player_uuid, slot_index)
                            );
                            """);
                }
            } catch (Exception e) {
                throw new RuntimeException("Не удалось инициализировать SQLite БД: " + dbPath, e);
            }
        }, dbExecutor).join();
    }

    @Override
    public void shutdown() {
        try {
            CompletableFuture.runAsync(() -> {
                if (connection != null) {
                    try {
                        connection.close();
                    } catch (SQLException ignored) {
                    }
                }
            }, dbExecutor).get(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        } finally {
            dbExecutor.shutdown();
        }
    }

    @Override
    public CompletableFuture<Map<String, Integer>> loadSkillTree(UUID playerUuid, String classId) {
        return CompletableFuture.supplyAsync(() -> {
            Map<String, Integer> result = new HashMap<>();
            String sql = "SELECT node_id, rank FROM nocto_skill_nodes WHERE player_uuid = ? AND class_id = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        result.put(rs.getString("node_id"), rs.getInt("rank"));
                    }
                }
                return result;
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки ветки навыков из SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Integer> loadSkillPoints(UUID playerUuid, String classId) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT available_points FROM nocto_skill_points WHERE player_uuid = ? AND class_id = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt("available_points") : 0;
                }
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки очков навыков из SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveSkillUpgrade(UUID playerUuid, String classId, String nodeId, int newRank, int remainingPoints) {
        return CompletableFuture.runAsync(() -> {
            long now = System.currentTimeMillis();
            String upsertNode = """
                    INSERT INTO nocto_skill_nodes (player_uuid, class_id, node_id, rank, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid, class_id, node_id)
                    DO UPDATE SET rank = excluded.rank, updated_at = excluded.updated_at;
                    """;
            String upsertPoints = """
                    INSERT INTO nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(player_uuid, class_id)
                    DO UPDATE SET available_points = excluded.available_points, updated_at = excluded.updated_at;
                    """;
            runInTransaction(() -> {
                try (PreparedStatement psNode = connection.prepareStatement(upsertNode);
                     PreparedStatement psPoints = connection.prepareStatement(upsertPoints)) {
                    psNode.setString(1, playerUuid.toString());
                    psNode.setString(2, classId);
                    psNode.setString(3, nodeId);
                    psNode.setInt(4, newRank);
                    psNode.setLong(5, now);
                    psNode.executeUpdate();

                    psPoints.setString(1, playerUuid.toString());
                    psPoints.setString(2, classId);
                    psPoints.setInt(3, remainingPoints);
                    psPoints.setLong(4, now);
                    psPoints.executeUpdate();
                }
            });
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveSkillPoints(UUID playerUuid, String classId, int availablePoints) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                    INSERT INTO nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(player_uuid, class_id)
                    DO UPDATE SET available_points = excluded.available_points, updated_at = excluded.updated_at;
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                ps.setInt(3, availablePoints);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка сохранения очков навыков в SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> resetSkillTree(UUID playerUuid, String classId, int totalPointsAfterReset) {
        return CompletableFuture.runAsync(() -> {
            long now = System.currentTimeMillis();
            String deleteNodes = "DELETE FROM nocto_skill_nodes WHERE player_uuid = ? AND class_id = ?";
            String upsertPoints = """
                    INSERT INTO nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT(player_uuid, class_id)
                    DO UPDATE SET available_points = excluded.available_points, updated_at = excluded.updated_at;
                    """;
            runInTransaction(() -> {
                try (PreparedStatement psDel = connection.prepareStatement(deleteNodes);
                     PreparedStatement psPts = connection.prepareStatement(upsertPoints)) {
                    psDel.setString(1, playerUuid.toString());
                    psDel.setString(2, classId);
                    psDel.executeUpdate();

                    psPts.setString(1, playerUuid.toString());
                    psPts.setString(2, classId);
                    psPts.setInt(3, totalPointsAfterReset);
                    psPts.setLong(4, now);
                    psPts.executeUpdate();
                }
            });
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<GachaPityState> loadGachaPity(UUID playerUuid, String bannerPoolId) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT pity_5, pity_4, guaranteed_5 FROM nocto_gacha_pity WHERE player_uuid = ? AND banner_pool = ?";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, bannerPoolId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new GachaPityState(
                                rs.getInt("pity_5"),
                                rs.getInt("pity_4"),
                                rs.getInt("guaranteed_5") != 0
                        );
                    }
                    return new GachaPityState(0, 0, false);
                }
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки гаранта гачи из SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveGachaPity(UUID playerUuid, String bannerPoolId, GachaPityState state) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                    INSERT INTO nocto_gacha_pity (player_uuid, banner_pool, pity_5, pity_4, guaranteed_5, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid, banner_pool)
                    DO UPDATE SET pity_5 = excluded.pity_5,
                                  pity_4 = excluded.pity_4,
                                  guaranteed_5 = excluded.guaranteed_5,
                                  updated_at = excluded.updated_at;
                    """;
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, bannerPoolId);
                ps.setInt(3, state.pity5());
                ps.setInt(4, state.pity4());
                ps.setInt(5, state.guaranteed5() ? 1 : 0);
                ps.setLong(6, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка сохранения гаранта гачи в SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<PartyState> loadPartyState(UUID playerUuid) {
        return CompletableFuture.supplyAsync(() -> {
            PartyState state = new PartyState();
            String metaSql = "SELECT active_slot FROM nocto_party_meta WHERE player_uuid = ?";
            String slotsSql = """
                    SELECT slot_index, hero_id, display_name, class_id, current_hp, max_hp, energy, max_energy, alive
                    FROM nocto_party_slots WHERE player_uuid = ?
                    """;
            try (PreparedStatement psMeta = connection.prepareStatement(metaSql);
                 PreparedStatement psSlots = connection.prepareStatement(slotsSql)) {
                psMeta.setString(1, playerUuid.toString());
                try (ResultSet rs = psMeta.executeQuery()) {
                    if (rs.next()) {
                        state.setActiveSlotIndex(rs.getInt("active_slot"));
                    }
                }
                psSlots.setString(1, playerUuid.toString());
                try (ResultSet rs = psSlots.executeQuery()) {
                    while (rs.next()) {
                        int idx = rs.getInt("slot_index");
                        state.setSlot(idx, new HeroSlotData(
                                idx,
                                rs.getString("hero_id"),
                                rs.getString("display_name"),
                                rs.getString("class_id"),
                                rs.getFloat("current_hp"),
                                rs.getFloat("max_hp"),
                                rs.getFloat("energy"),
                                rs.getFloat("max_energy"),
                                0,
                                rs.getInt("alive") != 0
                        ));
                    }
                }
                return state;
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки отряда из SQLite", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> savePartyState(UUID playerUuid, PartyState state) {
        if (playerUuid == null || state == null) {
            return CompletableFuture.completedFuture(null);
        }
        final int activeSlot;
        final java.util.List<HeroSlotData> snapshot;
        synchronized (state) {
            activeSlot = state.activeSlotIndex();
            snapshot = state.allSlots();
        }
        return CompletableFuture.runAsync(() -> {
            long now = System.currentTimeMillis();
            String upsertMeta = """
                    INSERT INTO nocto_party_meta (player_uuid, active_slot, updated_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT(player_uuid)
                    DO UPDATE SET active_slot = excluded.active_slot, updated_at = excluded.updated_at;
                    """;
            String upsertSlot = """
                    INSERT INTO nocto_party_slots (
                        player_uuid, slot_index, hero_id, display_name, class_id,
                        current_hp, max_hp, energy, max_energy, alive, updated_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT(player_uuid, slot_index)
                    DO UPDATE SET hero_id = excluded.hero_id,
                                  display_name = excluded.display_name,
                                  class_id = excluded.class_id,
                                  current_hp = excluded.current_hp,
                                  max_hp = excluded.max_hp,
                                  energy = excluded.energy,
                                  max_energy = excluded.max_energy,
                                  alive = excluded.alive,
                                  updated_at = excluded.updated_at;
                    """;
            runInTransaction(() -> {
                try (PreparedStatement psMeta = connection.prepareStatement(upsertMeta);
                     PreparedStatement psSlot = connection.prepareStatement(upsertSlot)) {
                    psMeta.setString(1, playerUuid.toString());
                    psMeta.setInt(2, activeSlot);
                    psMeta.setLong(3, now);
                    psMeta.executeUpdate();

                    for (HeroSlotData slot : snapshot) {
                        psSlot.setString(1, playerUuid.toString());
                        psSlot.setInt(2, slot.slotIndex());
                        psSlot.setString(3, slot.heroId() != null ? slot.heroId() : "");
                        psSlot.setString(4, slot.displayName() != null ? slot.displayName() : "");
                        psSlot.setString(5, slot.classId() != null ? slot.classId() : "");
                        psSlot.setFloat(6, slot.currentHp());
                        psSlot.setFloat(7, slot.maxHp());
                        psSlot.setFloat(8, slot.energy());
                        psSlot.setFloat(9, slot.maxEnergy());
                        psSlot.setInt(10, slot.alive() ? 1 : 0);
                        psSlot.setLong(11, now);
                        psSlot.executeUpdate();
                    }
                }
            });
        }, dbExecutor);
    }

    @FunctionalInterface
    private interface SqlWork {
        void run() throws SQLException;
    }

    private void runInTransaction(SqlWork work) {
        try {
            connection.setAutoCommit(false);
            work.run();
            connection.commit();
        } catch (SQLException e) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
            }
            throw new RuntimeException("Ошибка SQLite-транзакции", e);
        } finally {
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
            }
        }
    }
}
