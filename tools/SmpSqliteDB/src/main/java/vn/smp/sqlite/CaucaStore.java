package vn.smp.sqlite;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Lưu trữ toàn bộ dữ liệu câu cá (Giỏ cá ảo, Bộ sưu tập 16 ô, Thống kê)
 * trong 3 bảng SQLite riêng biệt bên trong smp_data.db:
 *   - cauca_bag   (uuid, tier, qty, total_value, locked, updated_at)
 *   - cauca_dex   (uuid, species, tier, caught_count, best_kg, updated_at)
 *   - cauca_stats (uuid, player_name, total_rare, total_money, best_kg, best_species, challenge_wins, updated_at)
 */
public final class CaucaStore {
    private final SqliteStore store;
    private final Logger logger;

    public CaucaStore(SqliteStore store, Logger logger) {
        this.store = store;
        this.logger = logger;
    }

    public synchronized void initTables() throws SQLException {
        Connection conn = store.getConnection();
        try (Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS cauca_bag ("
                    + "uuid TEXT NOT NULL, "
                    + "tier TEXT NOT NULL, "
                    + "qty INTEGER NOT NULL DEFAULT 0, "
                    + "total_value INTEGER NOT NULL DEFAULT 0, "
                    + "locked INTEGER NOT NULL DEFAULT 0, "
                    + "updated_at INTEGER NOT NULL, "
                    + "PRIMARY KEY (uuid, tier)"
                    + ");");
            st.execute("CREATE TABLE IF NOT EXISTS cauca_dex ("
                    + "uuid TEXT NOT NULL, "
                    + "species TEXT NOT NULL, "
                    + "tier TEXT NOT NULL, "
                    + "caught_count INTEGER NOT NULL DEFAULT 0, "
                    + "best_kg REAL NOT NULL DEFAULT 0, "
                    + "updated_at INTEGER NOT NULL, "
                    + "PRIMARY KEY (uuid, species, tier)"
                    + ");");
            st.execute("CREATE TABLE IF NOT EXISTS cauca_stats ("
                    + "uuid TEXT PRIMARY KEY, "
                    + "player_name TEXT NOT NULL DEFAULT '', "
                    + "total_rare INTEGER NOT NULL DEFAULT 0, "
                    + "total_money INTEGER NOT NULL DEFAULT 0, "
                    + "best_kg REAL NOT NULL DEFAULT 0, "
                    + "best_species TEXT NOT NULL DEFAULT '', "
                    + "challenge_wins INTEGER NOT NULL DEFAULT 0, "
                    + "updated_at INTEGER NOT NULL"
                    + ");");
        }
    }

    private long nowSec() {
        return System.currentTimeMillis() / 1000L;
    }

    private String normKey(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    public synchronized void recordCatch(UUID uuid, String playerName, String species, String tier, double kg, long price) {
        if (uuid == null || tier == null || species == null) {
            return;
        }
        String u = uuid.toString();
        String sp = normKey(species);
        String tr = normKey(tier);
        String pn = playerName == null ? "" : playerName;
        long safePrice = Math.max(0L, price);
        double safeKg = Math.max(0.0, Math.round(kg * 10.0) / 10.0);
        long ts = nowSec();

        try {
            Connection conn = store.getConnection();
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                // 1. Giỏ cá ảo (cauca_bag)
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO cauca_bag(uuid, tier, qty, total_value, locked, updated_at) "
                                + "VALUES (?, ?, 1, ?, 0, ?) "
                                + "ON CONFLICT(uuid, tier) DO UPDATE SET "
                                + "qty = qty + 1, "
                                + "total_value = total_value + excluded.total_value, "
                                + "updated_at = excluded.updated_at;")) {
                    ps.setString(1, u);
                    ps.setString(2, tr);
                    ps.setLong(3, safePrice);
                    ps.setLong(4, ts);
                    ps.executeUpdate();
                }

                // 2. Bộ sưu tập 16 ô (cauca_dex)
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO cauca_dex(uuid, species, tier, caught_count, best_kg, updated_at) "
                                + "VALUES (?, ?, ?, 1, ?, ?) "
                                + "ON CONFLICT(uuid, species, tier) DO UPDATE SET "
                                + "caught_count = caught_count + 1, "
                                + "best_kg = MAX(best_kg, excluded.best_kg), "
                                + "updated_at = excluded.updated_at;")) {
                    ps.setString(1, u);
                    ps.setString(2, sp);
                    ps.setString(3, tr);
                    ps.setDouble(4, safeKg);
                    ps.setLong(5, ts);
                    ps.executeUpdate();
                }

                // 3. Thống kê cá nhân (cauca_stats)
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO cauca_stats(uuid, player_name, total_rare, total_money, best_kg, best_species, challenge_wins, updated_at) "
                                + "VALUES (?, ?, 1, 0, ?, ?, 0, ?) "
                                + "ON CONFLICT(uuid) DO UPDATE SET "
                                + "player_name = excluded.player_name, "
                                + "total_rare = total_rare + 1, "
                                + "best_species = CASE WHEN excluded.best_kg > best_kg THEN excluded.best_species ELSE best_species END, "
                                + "best_kg = CASE WHEN excluded.best_kg > best_kg THEN excluded.best_kg ELSE best_kg END, "
                                + "updated_at = excluded.updated_at;")) {
                    ps.setString(1, u);
                    ps.setString(2, pn);
                    ps.setDouble(3, safeKg);
                    ps.setString(4, sp);
                    ps.setLong(5, ts);
                    ps.executeUpdate();
                }

                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(prevAuto);
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.recordCatch failed: " + e.getMessage());
        }
    }

    public synchronized int getBagQty(UUID uuid, String tier) {
        if (uuid == null || tier == null) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT qty FROM cauca_bag WHERE uuid = ? AND tier = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(tier));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getBagQty failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized long getBagValue(UUID uuid, String tier) {
        if (uuid == null || tier == null) {
            return 0L;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT total_value FROM cauca_bag WHERE uuid = ? AND tier = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(tier));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getBagValue failed: " + e.getMessage());
        }
        return 0L;
    }

    public synchronized boolean isBagLocked(UUID uuid, String tier) {
        if (uuid == null || tier == null) {
            return false;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT locked FROM cauca_bag WHERE uuid = ? AND tier = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(tier));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1) != 0;
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.isBagLocked failed: " + e.getMessage());
        }
        return false;
    }

    public synchronized boolean toggleBagLock(UUID uuid, String tier) {
        if (uuid == null || tier == null) {
            return false;
        }
        boolean next = !isBagLocked(uuid, tier);
        String u = uuid.toString();
        String tr = normKey(tier);
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO cauca_bag(uuid, tier, qty, total_value, locked, updated_at) "
                            + "VALUES (?, ?, 0, 0, ?, ?) "
                            + "ON CONFLICT(uuid, tier) DO UPDATE SET "
                            + "locked = excluded.locked, "
                            + "updated_at = excluded.updated_at;")) {
                ps.setString(1, u);
                ps.setString(2, tr);
                ps.setInt(3, next ? 1 : 0);
                ps.setLong(4, nowSec());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.toggleBagLock failed: " + e.getMessage());
        }
        return next;
    }

    public synchronized void clearBagTier(UUID uuid, String tier) {
        if (uuid == null || tier == null) {
            return;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE cauca_bag SET qty = 0, total_value = 0, updated_at = ? WHERE uuid = ? AND tier = ?;")) {
                ps.setLong(1, nowSec());
                ps.setString(2, uuid.toString());
                ps.setString(3, normKey(tier));
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.clearBagTier failed: " + e.getMessage());
        }
    }

    public synchronized int getDexCount(UUID uuid, String species, String tier) {
        if (uuid == null || species == null || tier == null) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT caught_count FROM cauca_dex WHERE uuid = ? AND species = ? AND tier = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(species));
                ps.setString(3, normKey(tier));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getDexCount failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized double getDexBestKg(UUID uuid, String species, String tier) {
        if (uuid == null || species == null || tier == null) {
            return 0.0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT best_kg FROM cauca_dex WHERE uuid = ? AND species = ? AND tier = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(species));
                ps.setString(3, normKey(tier));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getDouble(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getDexBestKg failed: " + e.getMessage());
        }
        return 0.0;
    }

    public synchronized int getDexDiscoveredTotal(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM cauca_dex WHERE uuid = ? AND caught_count > 0;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getDexDiscoveredTotal failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized void addEarned(UUID uuid, String playerName, long amount) {
        if (uuid == null || amount <= 0L) {
            return;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO cauca_stats(uuid, player_name, total_rare, total_money, best_kg, best_species, challenge_wins, updated_at) "
                            + "VALUES (?, ?, 0, ?, 0, '', 0, ?) "
                            + "ON CONFLICT(uuid) DO UPDATE SET "
                            + "player_name = excluded.player_name, "
                            + "total_money = total_money + excluded.total_money, "
                            + "updated_at = excluded.updated_at;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, playerName == null ? "" : playerName);
                ps.setLong(3, amount);
                ps.setLong(4, nowSec());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.addEarned failed: " + e.getMessage());
        }
    }

    public synchronized void addChallengeWin(UUID uuid, String playerName, long earned) {
        if (uuid == null) {
            return;
        }
        long safeEarned = Math.max(0L, earned);
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO cauca_stats(uuid, player_name, total_rare, total_money, best_kg, best_species, challenge_wins, updated_at) "
                            + "VALUES (?, ?, 0, ?, 0, '', 1, ?) "
                            + "ON CONFLICT(uuid) DO UPDATE SET "
                            + "player_name = excluded.player_name, "
                            + "total_money = total_money + excluded.total_money, "
                            + "challenge_wins = challenge_wins + 1, "
                            + "updated_at = excluded.updated_at;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, playerName == null ? "" : playerName);
                ps.setLong(3, safeEarned);
                ps.setLong(4, nowSec());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.addChallengeWin failed: " + e.getMessage());
        }
    }

    public synchronized int getTotalRare(UUID uuid) {
        return getStatInt(uuid, "total_rare");
    }

    public synchronized long getTotalMoney(UUID uuid) {
        return getStatLong(uuid, "total_money");
    }

    public synchronized double getBestKg(UUID uuid) {
        return getStatDouble(uuid, "best_kg");
    }

    public synchronized String getBestSpecies(UUID uuid) {
        if (uuid == null) {
            return "";
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT best_species FROM cauca_stats WHERE uuid = ?;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String s = rs.getString(1);
                        return s == null ? "" : s;
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.getBestSpecies failed: " + e.getMessage());
        }
        return "";
    }

    public synchronized int getChallengeWins(UUID uuid) {
        return getStatInt(uuid, "challenge_wins");
    }

    private int getStatInt(UUID uuid, String col) {
        if (uuid == null) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + col + " FROM cauca_stats WHERE uuid = ?;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore." + col + " failed: " + e.getMessage());
        }
        return 0;
    }

    private long getStatLong(UUID uuid, String col) {
        if (uuid == null) {
            return 0L;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + col + " FROM cauca_stats WHERE uuid = ?;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore." + col + " failed: " + e.getMessage());
        }
        return 0L;
    }

    private double getStatDouble(UUID uuid, String col) {
        if (uuid == null) {
            return 0.0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT " + col + " FROM cauca_stats WHERE uuid = ?;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getDouble(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore." + col + " failed: " + e.getMessage());
        }
        return 0.0;
    }

    public synchronized int deletePlayerData(String uuidStr) {
        if (uuidStr == null || uuidStr.isBlank()) {
            return 0;
        }
        String u = uuidStr.trim();
        int deleted = 0;
        try {
            Connection conn = store.getConnection();
            boolean prevAuto = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                for (String table : new String[]{"cauca_bag", "cauca_dex", "cauca_stats"}) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "DELETE FROM " + table + " WHERE uuid = ?;")) {
                        ps.setString(1, u);
                        deleted += ps.executeUpdate();
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(prevAuto);
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.deletePlayerData failed (" + u + "): " + e.getMessage());
        }
        return deleted;
    }

    public synchronized int countRows(String table) {
        if (!"cauca_bag".equals(table) && !"cauca_dex".equals(table) && !"cauca_stats".equals(table)) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table + ";")) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            logger.warning("CaucaStore.countRows failed (" + table + "): " + e.getMessage());
        }
        return 0;
    }
}
