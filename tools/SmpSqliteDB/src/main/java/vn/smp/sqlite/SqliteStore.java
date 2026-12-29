package vn.smp.sqlite;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public final class SqliteStore {
    private final File dbFile;
    private final Logger logger;
    private Connection connection;

    public SqliteStore(File dbFile, Logger logger) {
        this.dbFile = dbFile;
        this.logger = logger;
    }

    public synchronized void open() throws SQLException {
        File parent = dbFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException e) {
            logger.warning("org.sqlite.JDBC not directly found, relying on DriverManager SPI: " + e.getMessage());
        }
        String url = "jdbc:sqlite:" + dbFile.getAbsolutePath();
        connection = DriverManager.getConnection(url);
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA synchronous=NORMAL;");
            st.execute("PRAGMA busy_timeout=5000;");
            st.execute("CREATE TABLE IF NOT EXISTS kv_store ("
                    + "ns TEXT NOT NULL, "
                    + "k TEXT NOT NULL, "
                    + "v TEXT NOT NULL, "
                    + "updated_at INTEGER NOT NULL, "
                    + "PRIMARY KEY (ns, k)"
                    + ");");
            st.execute("CREATE INDEX IF NOT EXISTS idx_kv_ns ON kv_store(ns);");
            st.execute("CREATE TABLE IF NOT EXISTS event_log ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "category TEXT NOT NULL, "
                    + "actor TEXT NOT NULL, "
                    + "detail TEXT NOT NULL, "
                    + "created_at INTEGER NOT NULL"
                    + ");");
            st.execute("CREATE INDEX IF NOT EXISTS idx_event_cat ON event_log(category);");
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                logger.warning("Error closing SQLite connection: " + e.getMessage());
            }
            connection = null;
        }
    }

    private void ensureOpen() throws SQLException {
        if (connection == null || connection.isClosed()) {
            open();
        }
    }

    public synchronized Connection getConnection() throws SQLException {
        ensureOpen();
        return connection;
    }

    public synchronized String get(String ns, String key) {
        if (ns == null || key == null) {
            return null;
        }
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT v FROM kv_store WHERE ns = ? AND k = ?;")) {
                ps.setString(1, ns);
                ps.setString(2, key);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("SQLite get failed (" + ns + ":" + key + "): " + e.getMessage());
        }
        return null;
    }

    public synchronized void set(String ns, String key, String value) {
        if (ns == null || key == null) {
            return;
        }
        if (value == null) {
            delete(ns, key);
            return;
        }
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO kv_store(ns, k, v, updated_at) VALUES (?, ?, ?, ?) "
                            + "ON CONFLICT(ns, k) DO UPDATE SET v = excluded.v, updated_at = excluded.updated_at;")) {
                ps.setString(1, ns);
                ps.setString(2, key);
                ps.setString(3, value);
                ps.setLong(4, System.currentTimeMillis() / 1000L);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("SQLite set failed (" + ns + ":" + key + "): " + e.getMessage());
        }
    }

    public synchronized void delete(String ns, String key) {
        if (ns == null || key == null) {
            return;
        }
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM kv_store WHERE ns = ? AND k = ?;")) {
                ps.setString(1, ns);
                ps.setString(2, key);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("SQLite delete failed (" + ns + ":" + key + "): " + e.getMessage());
        }
    }

    public synchronized int deletePlayerKv(String uuidStr) {
        if (uuidStr == null || uuidStr.isBlank()) {
            return 0;
        }
        String u = uuidStr.trim();
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM kv_store WHERE ns = ? OR k LIKE ?;")) {
                ps.setString(1, "disc_" + u);
                ps.setString(2, "%" + u + "%");
                return ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("SQLite deletePlayerKv failed (" + u + "): " + e.getMessage());
        }
        return 0;
    }

    public synchronized int deletePlayerLogs(String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return 0;
        }
        String pat = "%" + playerName.trim() + "%";
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM event_log WHERE actor LIKE ? OR detail LIKE ?;")) {
                ps.setString(1, pat);
                ps.setString(2, pat);
                return ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("SQLite deletePlayerLogs failed (" + playerName + "): " + e.getMessage());
        }
        return 0;
    }

    public synchronized String[] keys(String ns) {
        List<String> out = new ArrayList<>();
        if (ns == null) {
            return new String[0];
        }
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT k FROM kv_store WHERE ns = ? ORDER BY k ASC;")) {
                ps.setString(1, ns);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(rs.getString(1));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("SQLite keys failed (" + ns + "): " + e.getMessage());
        }
        return out.toArray(new String[0]);
    }

    public synchronized void logEvent(String category, String actor, String detail) {
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO event_log(category, actor, detail, created_at) VALUES (?, ?, ?, ?);")) {
                ps.setString(1, category == null ? "general" : category);
                ps.setString(2, actor == null ? "system" : actor);
                ps.setString(3, detail == null ? "" : detail);
                ps.setLong(4, System.currentTimeMillis() / 1000L);
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("SQLite logEvent failed: " + e.getMessage());
        }
    }

    public synchronized int countKeys(String ns) {
        try {
            ensureOpen();
            String sql = (ns == null || ns.isEmpty())
                    ? "SELECT COUNT(*) FROM kv_store;"
                    : "SELECT COUNT(*) FROM kv_store WHERE ns = ?;";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                if (ns != null && !ns.isEmpty()) {
                    ps.setString(1, ns);
                }
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("SQLite countKeys failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized int countLogs() {
        try {
            ensureOpen();
            try (Statement st = connection.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM event_log;")) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            logger.warning("SQLite countLogs failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized List<String> recentLogs(int limit) {
        List<String> lines = new ArrayList<>();
        int safeLimit = Math.max(1, Math.min(50, limit));
        try {
            ensureOpen();
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT id, category, actor, detail FROM event_log ORDER BY id DESC LIMIT ?;")) {
                ps.setInt(1, safeLimit);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        lines.add("#" + rs.getInt(1) + " [" + rs.getString(2) + "] "
                                + rs.getString(3) + ": " + rs.getString(4));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("SQLite recentLogs failed: " + e.getMessage());
        }
        return lines;
    }

    public File getDbFile() {
        return dbFile;
    }
}
