package com.noctolisium.noctofabric.core.storage;

import com.noctolisium.noctofabric.api.party.HeroSlotData;
import com.noctolisium.noctofabric.api.party.PartyState;
import com.noctolisium.noctofabric.api.storage.NoctoStorageProvider;
import com.noctolisium.noctofabric.core.config.NoctoConfigLoader.PostgresSettings;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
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
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Продакшен-провайдер PostgreSQL для NoctoStorageProvider (совместим с Supabase Transaction Pooler и обычным PostgreSQL).
 * Использует пул HikariCP и выделенный асинхронный пул потоков, чтобы не блокировать тик сервера 20 TPS.
 */
public final class PostgresStorageProvider implements NoctoStorageProvider {
    private final PostgresSettings settings;
    private final String schema;
    private final ExecutorService dbExecutor;
    private HikariDataSource dataSource;

    public PostgresStorageProvider(PostgresSettings settings) {
        this.settings = settings;
        this.schema = sanitizeIdentifier(settings.schema(), "public");
        AtomicInteger threadIdx = new AtomicInteger(1);
        this.dbExecutor = Executors.newFixedThreadPool(
                Math.max(2, settings.maxPoolSize()),
                r -> {
                    Thread t = new Thread(r, "NoctoFabric-Postgres-IO-" + threadIdx.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                }
        );
    }

    @Override
    public String providerId() {
        return "postgresql";
    }

    @Override
    public void initialize() {
        if (settings.jdbcUrl() == null || settings.jdbcUrl().isBlank()) {
            throw new IllegalStateException(
                    "Не задан storage.postgresql.jdbc_url (или переменная окружения NOCTO_DB_URL)"
            );
        }

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("NoctoFabric-PG");
        hikari.setDriverClassName("org.postgresql.Driver");
        hikari.setJdbcUrl(normalizeJdbcUrl(settings.jdbcUrl()));
        if (settings.username() != null && !settings.username().isBlank()) {
            hikari.setUsername(settings.username());
        }
        if (settings.password() != null && !settings.password().isBlank()) {
            hikari.setPassword(settings.password());
        }
        hikari.setMaximumPoolSize(settings.maxPoolSize());
        hikari.setMinimumIdle(Math.min(2, settings.maxPoolSize()));
        hikari.setConnectionTimeout(10_000);
        hikari.setIdleTimeout(300_000);
        hikari.setMaxLifetime(1_200_000);

        // КРИТИЧНО для Supabase Transaction Pooler (PgBouncer на порту 6543):
        // отключаем серверные prepared statements, чтобы избежать ошибок "prepared statement already exists"
        if (settings.supabasePoolerMode()) {
            hikari.addDataSourceProperty("prepareThreshold", "0");
            hikari.addDataSourceProperty("preferQueryMode", "simple");
        }

        this.dataSource = new HikariDataSource(hikari);
        initSchema();
    }

    private void initSchema() {
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("""
                    CREATE TABLE IF NOT EXISTS %s.nocto_skill_nodes (
                        player_uuid TEXT NOT NULL,
                        class_id    TEXT NOT NULL,
                        node_id     TEXT NOT NULL,
                        rank        INTEGER NOT NULL,
                        updated_at  BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, class_id, node_id)
                    );
                    """.formatted(schema));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS %s.nocto_skill_points (
                        player_uuid      TEXT NOT NULL,
                        class_id         TEXT NOT NULL,
                        available_points INTEGER NOT NULL,
                        updated_at       BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, class_id)
                    );
                    """.formatted(schema));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS %s.nocto_gacha_pity (
                        player_uuid  TEXT NOT NULL,
                        banner_pool  TEXT NOT NULL,
                        pity_5       INTEGER NOT NULL,
                        pity_4       INTEGER NOT NULL,
                        guaranteed_5 BOOLEAN NOT NULL,
                        updated_at   BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, banner_pool)
                    );
                    """.formatted(schema));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS %s.nocto_party_meta (
                        player_uuid TEXT NOT NULL PRIMARY KEY,
                        active_slot INTEGER NOT NULL,
                        updated_at  BIGINT NOT NULL
                    );
                    """.formatted(schema));

            st.execute("""
                    CREATE TABLE IF NOT EXISTS %s.nocto_party_slots (
                        player_uuid  TEXT NOT NULL,
                        slot_index   INTEGER NOT NULL,
                        hero_id      TEXT NOT NULL,
                        display_name TEXT NOT NULL,
                        class_id     TEXT NOT NULL,
                        current_hp   REAL NOT NULL,
                        max_hp       REAL NOT NULL,
                        energy       REAL NOT NULL,
                        max_energy   REAL NOT NULL,
                        alive        BOOLEAN NOT NULL,
                        updated_at   BIGINT NOT NULL,
                        PRIMARY KEY (player_uuid, slot_index)
                    );
                    """.formatted(schema));
        } catch (SQLException e) {
            throw new RuntimeException("Ошибка инициализации таблиц NoctoFabric в PostgreSQL", e);
        }
    }

    @Override
    public void shutdown() {
        dbExecutor.shutdown();
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    @Override
    public CompletableFuture<Map<String, Integer>> loadSkillTree(UUID playerUuid, String classId) {
        return CompletableFuture.supplyAsync(() -> {
            Map<String, Integer> result = new HashMap<>();
            String sql = "SELECT node_id, rank FROM " + schema + ".nocto_skill_nodes WHERE player_uuid = ? AND class_id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        result.put(rs.getString("node_id"), rs.getInt("rank"));
                    }
                }
                return result;
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки ветки навыков из PostgreSQL", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Integer> loadSkillPoints(UUID playerUuid, String classId) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT available_points FROM " + schema + ".nocto_skill_points WHERE player_uuid = ? AND class_id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getInt("available_points") : 0;
                }
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки очков навыков из PostgreSQL", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveSkillUpgrade(UUID playerUuid, String classId, String nodeId, int newRank, int remainingPoints) {
        return CompletableFuture.runAsync(() -> {
            long now = System.currentTimeMillis();
            String upsertNode = """
                    INSERT INTO %s.nocto_skill_nodes (player_uuid, class_id, node_id, rank, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (player_uuid, class_id, node_id)
                    DO UPDATE SET rank = EXCLUDED.rank, updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);
            String upsertPoints = """
                    INSERT INTO %s.nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (player_uuid, class_id)
                    DO UPDATE SET available_points = EXCLUDED.available_points, updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);

            runInTransaction(conn -> {
                try (PreparedStatement psNode = conn.prepareStatement(upsertNode);
                     PreparedStatement psPts = conn.prepareStatement(upsertPoints)) {
                    psNode.setString(1, playerUuid.toString());
                    psNode.setString(2, classId);
                    psNode.setString(3, nodeId);
                    psNode.setInt(4, newRank);
                    psNode.setLong(5, now);
                    psNode.executeUpdate();

                    psPts.setString(1, playerUuid.toString());
                    psPts.setString(2, classId);
                    psPts.setInt(3, remainingPoints);
                    psPts.setLong(4, now);
                    psPts.executeUpdate();
                }
            });
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveSkillPoints(UUID playerUuid, String classId, int availablePoints) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                    INSERT INTO %s.nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (player_uuid, class_id)
                    DO UPDATE SET available_points = EXCLUDED.available_points, updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, classId);
                ps.setInt(3, availablePoints);
                ps.setLong(4, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка сохранения очков навыков в PostgreSQL", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> resetSkillTree(UUID playerUuid, String classId, int totalPointsAfterReset) {
        return CompletableFuture.runAsync(() -> {
            long now = System.currentTimeMillis();
            String deleteNodes = "DELETE FROM " + schema + ".nocto_skill_nodes WHERE player_uuid = ? AND class_id = ?";
            String upsertPoints = """
                    INSERT INTO %s.nocto_skill_points (player_uuid, class_id, available_points, updated_at)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (player_uuid, class_id)
                    DO UPDATE SET available_points = EXCLUDED.available_points, updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);

            runInTransaction(conn -> {
                try (PreparedStatement psDel = conn.prepareStatement(deleteNodes);
                     PreparedStatement psPts = conn.prepareStatement(upsertPoints)) {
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
            String sql = "SELECT pity_5, pity_4, guaranteed_5 FROM " + schema + ".nocto_gacha_pity WHERE player_uuid = ? AND banner_pool = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, bannerPoolId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return new GachaPityState(
                                rs.getInt("pity_5"),
                                rs.getInt("pity_4"),
                                rs.getBoolean("guaranteed_5")
                        );
                    }
                    return new GachaPityState(0, 0, false);
                }
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки гаранта гачи из PostgreSQL", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<Void> saveGachaPity(UUID playerUuid, String bannerPoolId, GachaPityState state) {
        return CompletableFuture.runAsync(() -> {
            String sql = """
                    INSERT INTO %s.nocto_gacha_pity (player_uuid, banner_pool, pity_5, pity_4, guaranteed_5, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?)
                    ON CONFLICT (player_uuid, banner_pool)
                    DO UPDATE SET pity_5 = EXCLUDED.pity_5,
                                  pity_4 = EXCLUDED.pity_4,
                                  guaranteed_5 = EXCLUDED.guaranteed_5,
                                  updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, playerUuid.toString());
                ps.setString(2, bannerPoolId);
                ps.setInt(3, state.pity5());
                ps.setInt(4, state.pity4());
                ps.setBoolean(5, state.guaranteed5());
                ps.setLong(6, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка сохранения гаранта гачи в PostgreSQL", e);
            }
        }, dbExecutor);
    }

    @Override
    public CompletableFuture<PartyState> loadPartyState(UUID playerUuid) {
        return CompletableFuture.supplyAsync(() -> {
            PartyState state = new PartyState();
            String metaSql = "SELECT active_slot FROM " + schema + ".nocto_party_meta WHERE player_uuid = ?";
            String slotsSql = "SELECT slot_index, hero_id, display_name, class_id, current_hp, max_hp, energy, max_energy, alive FROM " + schema + ".nocto_party_slots WHERE player_uuid = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement psMeta = conn.prepareStatement(metaSql);
                 PreparedStatement psSlots = conn.prepareStatement(slotsSql)) {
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
                                rs.getBoolean("alive")
                        ));
                    }
                }
                return state;
            } catch (SQLException e) {
                throw new RuntimeException("Ошибка загрузки отряда из PostgreSQL", e);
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
                    INSERT INTO %s.nocto_party_meta (player_uuid, active_slot, updated_at)
                    VALUES (?, ?, ?)
                    ON CONFLICT (player_uuid)
                    DO UPDATE SET active_slot = EXCLUDED.active_slot, updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);
            String upsertSlot = """
                    INSERT INTO %s.nocto_party_slots (
                        player_uuid, slot_index, hero_id, display_name, class_id,
                        current_hp, max_hp, energy, max_energy, alive, updated_at
                    )
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (player_uuid, slot_index)
                    DO UPDATE SET hero_id = EXCLUDED.hero_id,
                                  display_name = EXCLUDED.display_name,
                                  class_id = EXCLUDED.class_id,
                                  current_hp = EXCLUDED.current_hp,
                                  max_hp = EXCLUDED.max_hp,
                                  energy = EXCLUDED.energy,
                                  max_energy = EXCLUDED.max_energy,
                                  alive = EXCLUDED.alive,
                                  updated_at = EXCLUDED.updated_at;
                    """.formatted(schema);
            runInTransaction(conn -> {
                try (PreparedStatement psMeta = conn.prepareStatement(upsertMeta);
                     PreparedStatement psSlot = conn.prepareStatement(upsertSlot)) {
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
                        psSlot.setBoolean(10, slot.alive());
                        psSlot.setLong(11, now);
                        psSlot.executeUpdate();
                    }
                }
            });
        }, dbExecutor);
    }

    @FunctionalInterface
    private interface TxWork {
        void run(Connection conn) throws SQLException;
    }

    private void runInTransaction(TxWork work) {
        try (Connection conn = dataSource.getConnection()) {
            boolean prevAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                work.run(conn);
                conn.commit();
            } catch (SQLException e) {
                try {
                    conn.rollback();
                } catch (SQLException ignored) {
                }
                throw e;
            } finally {
                conn.setAutoCommit(prevAutoCommit);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Ошибка PostgreSQL-транзакции", e);
        }
    }

    private static String normalizeJdbcUrl(String rawUrl) {
        String trimmed = rawUrl.trim();
        if (trimmed.startsWith("postgresql://")) {
            return "jdbc:" + trimmed;
        }
        if (trimmed.startsWith("postgres://")) {
            return "jdbc:postgresql://" + trimmed.substring("postgres://".length());
        }
        return trimmed;
    }

    private static String sanitizeIdentifier(String candidate, String fallback) {
        if (candidate != null && candidate.matches("[a-zA-Z_][a-zA-Z0-9_]*")) {
            return candidate;
        }
        return fallback;
    }
}
