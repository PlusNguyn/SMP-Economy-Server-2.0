package vn.smp.sqlite;

import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Lưu trữ Kho Nhận Thưởng / Túi Đồ Ảo (/tui, /kho) trong 2 bảng SQLite riêng biệt:
 *   - tui_mailbox (id, uuid, item_b64, source, created_at) — hộp thư 1 chiều (chỉ nhận, chống dupe)
 *   - tui_virtual (uuid, item_key, qty, updated_at)        — vật phẩm ảo cộng dồn (vé, điểm, bùa...)
 */
public final class TuiStore {
    private final SqliteStore store;
    private final Logger logger;

    public TuiStore(SqliteStore store, Logger logger) {
        this.store = store;
        this.logger = logger;
    }

    public synchronized void initTables() throws SQLException {
        Connection conn = store.getConnection();
        try (Statement st = conn.createStatement()) {
            st.execute("CREATE TABLE IF NOT EXISTS tui_mailbox ("
                    + "id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "uuid TEXT NOT NULL, "
                    + "item_b64 TEXT NOT NULL, "
                    + "source TEXT NOT NULL DEFAULT '', "
                    + "created_at INTEGER NOT NULL"
                    + ");");
            st.execute("CREATE INDEX IF NOT EXISTS idx_tui_mailbox_uuid ON tui_mailbox(uuid);");
            st.execute("CREATE TABLE IF NOT EXISTS tui_virtual ("
                    + "uuid TEXT NOT NULL, "
                    + "item_key TEXT NOT NULL, "
                    + "qty INTEGER NOT NULL DEFAULT 0, "
                    + "updated_at INTEGER NOT NULL, "
                    + "PRIMARY KEY (uuid, item_key)"
                    + ");");
        }
    }

    private long nowSec() {
        return System.currentTimeMillis() / 1000L;
    }

    private String normKey(String s) {
        return s == null ? "" : s.trim().toLowerCase();
    }

    private String encodeItem(ItemStack item) {
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    private ItemStack decodeItem(String b64) {
        if (b64 == null || b64.isEmpty()) {
            return null;
        }
        try {
            byte[] data = Base64.getDecoder().decode(b64);
            return ItemStack.deserializeBytes(data);
        } catch (Exception e) {
            logger.warning("TuiStore.decodeItem failed: " + e.getMessage());
            return null;
        }
    }

    /** Kiểm tra 36 ô túi đồ chính có chứa vừa toàn bộ stack hay không (không tính giáp/tay phụ). */
    public static boolean canFitItem(Player p, ItemStack item) {
        if (p == null || item == null || item.getType().isAir()) {
            return false;
        }
        int remaining = item.getAmount();
        int maxStack = Math.max(1, item.getMaxStackSize());
        PlayerInventory inv = p.getInventory();
        ItemStack[] storage = inv.getStorageContents();
        for (ItemStack slot : storage) {
            if (slot == null || slot.getType().isAir()) {
                remaining -= maxStack;
            } else if (slot.isSimilar(item)) {
                int space = maxStack - slot.getAmount();
                if (space > 0) {
                    remaining -= space;
                }
            }
            if (remaining <= 0) {
                return true;
            }
        }
        return false;
    }

    // ==================== MAILBOX (1-WAY) ====================
    public synchronized boolean addMailboxItem(UUID uuid, ItemStack item, String source) {
        if (uuid == null || item == null || item.getType().isAir()) {
            return false;
        }
        String b64;
        try {
            b64 = encodeItem(item);
        } catch (Exception e) {
            logger.warning("TuiStore.encodeItem failed: " + e.getMessage());
            return false;
        }
        String src = (source == null || source.isEmpty()) ? "Hệ thống" : source;
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO tui_mailbox(uuid, item_b64, source, created_at) VALUES (?, ?, ?, ?);")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, b64);
                ps.setString(3, src);
                ps.setLong(4, nowSec());
                ps.executeUpdate();
                return true;
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.addMailboxItem failed: " + e.getMessage());
            return false;
        }
    }

    public synchronized int countMailbox(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT COUNT(*) FROM tui_mailbox WHERE uuid = ?;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getInt(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.countMailbox failed: " + e.getMessage());
        }
        return 0;
    }

    public synchronized Number[] getMailboxIds(UUID uuid, int page, int pageSize) {
        if (uuid == null) {
            return new Number[0];
        }
        int safeSize = Math.max(1, Math.min(54, pageSize));
        int safePage = Math.max(1, page);
        int offset = (safePage - 1) * safeSize;
        List<Number> out = new ArrayList<>();
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id FROM tui_mailbox WHERE uuid = ? ORDER BY id ASC LIMIT ? OFFSET ?;")) {
                ps.setString(1, uuid.toString());
                ps.setInt(2, safeSize);
                ps.setInt(3, offset);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(rs.getLong(1));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.getMailboxIds failed: " + e.getMessage());
        }
        return out.toArray(new Number[0]);
    }

    public synchronized ItemStack getMailboxItem(UUID uuid, long id) {
        if (uuid == null || id <= 0) {
            return null;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT item_b64 FROM tui_mailbox WHERE id = ? AND uuid = ?;")) {
                ps.setLong(1, id);
                ps.setString(2, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return decodeItem(rs.getString(1));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.getMailboxItem failed: " + e.getMessage());
        }
        return null;
    }

    public synchronized String getMailboxSource(UUID uuid, long id) {
        if (uuid == null || id <= 0) {
            return "";
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT source FROM tui_mailbox WHERE id = ? AND uuid = ?;")) {
                ps.setLong(1, id);
                ps.setString(2, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        String s = rs.getString(1);
                        return s == null ? "" : s;
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.getMailboxSource failed: " + e.getMessage());
        }
        return "";
    }

    /**
     * Rút 1 vật phẩm từ hộp thư (atomic, chống dupe tuyệt đối):
     * kiểm tra quyền sở hữu + kiểm tra đủ chỗ trống + xóa khỏi DB trước khi addItem.
     * Trả về: "OK" | "FULL" | "MISSING"
     */
    public synchronized String claimMailboxItem(Player p, long id) {
        if (p == null || !p.isOnline() || id <= 0) {
            return "MISSING";
        }
        String u = p.getUniqueId().toString();
        ItemStack stack;
        try {
            Connection conn = store.getConnection();
            String b64 = null;
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT item_b64 FROM tui_mailbox WHERE id = ? AND uuid = ?;")) {
                ps.setLong(1, id);
                ps.setString(2, u);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        b64 = rs.getString(1);
                    }
                }
            }
            if (b64 == null) {
                return "MISSING";
            }
            stack = decodeItem(b64);
            if (stack == null || stack.getType().isAir()) {
                // Xóa bản ghi hỏng để không kẹt slot
                try (PreparedStatement del = conn.prepareStatement(
                        "DELETE FROM tui_mailbox WHERE id = ? AND uuid = ?;")) {
                    del.setLong(1, id);
                    del.setString(2, u);
                    del.executeUpdate();
                }
                return "MISSING";
            }
            if (!canFitItem(p, stack)) {
                return "FULL";
            }
            int deleted;
            try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM tui_mailbox WHERE id = ? AND uuid = ?;")) {
                del.setLong(1, id);
                del.setString(2, u);
                deleted = del.executeUpdate();
            }
            if (deleted <= 0) {
                return "MISSING";
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.claimMailboxItem failed: " + e.getMessage());
            return "MISSING";
        }
        p.getInventory().addItem(stack);
        return "OK";
    }

    public synchronized int claimAllMailbox(Player p) {
        if (p == null || !p.isOnline()) {
            return 0;
        }
        List<Long> ids = new ArrayList<>();
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT id FROM tui_mailbox WHERE uuid = ? ORDER BY id ASC;")) {
                ps.setString(1, p.getUniqueId().toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        ids.add(rs.getLong(1));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.claimAllMailbox query failed: " + e.getMessage());
            return 0;
        }
        int claimed = 0;
        for (long id : ids) {
            String res = claimMailboxItem(p, id);
            if ("OK".equals(res)) {
                claimed++;
            } else if ("FULL".equals(res)) {
                // Tiếp tục thử các món nhỏ/stackable khác hoặc dừng nếu túi đầy hoàn toàn
                continue;
            }
        }
        return claimed;
    }

    // ==================== VIRTUAL ITEMS ====================
    public synchronized long getVirtualQty(UUID uuid, String key) {
        if (uuid == null || key == null) {
            return 0L;
        }
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT qty FROM tui_virtual WHERE uuid = ? AND item_key = ?;")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, normKey(key));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getLong(1);
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.getVirtualQty failed: " + e.getMessage());
        }
        return 0L;
    }

    public synchronized void setVirtualQty(UUID uuid, String key, long qty) {
        if (uuid == null || key == null) {
            return;
        }
        long safeQty = Math.max(0L, qty);
        String u = uuid.toString();
        String k = normKey(key);
        try {
            Connection conn = store.getConnection();
            if (safeQty == 0L) {
                try (PreparedStatement del = conn.prepareStatement(
                        "DELETE FROM tui_virtual WHERE uuid = ? AND item_key = ?;")) {
                    del.setString(1, u);
                    del.setString(2, k);
                    del.executeUpdate();
                }
                return;
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO tui_virtual(uuid, item_key, qty, updated_at) VALUES (?, ?, ?, ?) "
                            + "ON CONFLICT(uuid, item_key) DO UPDATE SET qty = excluded.qty, updated_at = excluded.updated_at;")) {
                ps.setString(1, u);
                ps.setString(2, k);
                ps.setLong(3, safeQty);
                ps.setLong(4, nowSec());
                ps.executeUpdate();
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.setVirtualQty failed: " + e.getMessage());
        }
    }

    public synchronized void addVirtualQty(UUID uuid, String key, long delta) {
        if (uuid == null || key == null || delta == 0L) {
            return;
        }
        long cur = getVirtualQty(uuid, key);
        setVirtualQty(uuid, key, Math.max(0L, cur + delta));
    }

    public synchronized boolean consumeVirtualQty(UUID uuid, String key, long amount) {
        if (uuid == null || key == null || amount <= 0L) {
            return false;
        }
        long cur = getVirtualQty(uuid, key);
        if (cur < amount) {
            return false;
        }
        setVirtualQty(uuid, key, cur - amount);
        return true;
    }

    public synchronized String[] listVirtualKeys(UUID uuid) {
        if (uuid == null) {
            return new String[0];
        }
        List<String> out = new ArrayList<>();
        try {
            Connection conn = store.getConnection();
            try (PreparedStatement ps = conn.prepareStatement(
                    "SELECT item_key FROM tui_virtual WHERE uuid = ? AND qty > 0 ORDER BY item_key ASC;")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(rs.getString(1));
                    }
                }
            }
        } catch (SQLException e) {
            logger.warning("TuiStore.listVirtualKeys failed: " + e.getMessage());
        }
        return out.toArray(new String[0]);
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
                for (String table : new String[]{"tui_mailbox", "tui_virtual"}) {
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
            logger.warning("TuiStore.deletePlayerData failed (" + u + "): " + e.getMessage());
        }
        return deleted;
    }

    public synchronized int countRows(String table) {
        if (!"tui_mailbox".equals(table) && !"tui_virtual".equals(table)) {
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
            logger.warning("TuiStore.countRows failed (" + table + "): " + e.getMessage());
        }
        return 0;
    }
}
