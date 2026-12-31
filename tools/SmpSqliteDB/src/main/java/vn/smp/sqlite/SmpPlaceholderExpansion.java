package vn.smp.sqlite;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

public final class SmpPlaceholderExpansion extends PlaceholderExpansion {
    private final SqliteStore store;
    private final String version;

    public SmpPlaceholderExpansion(SqliteStore store, String version) {
        this.store = store;
        this.version = version;
    }

    @Override
    public String getIdentifier() {
        return "smp";
    }

    @Override
    public String getAuthor() {
        return "SMP";
    }

    @Override
    public String getVersion() {
        return version;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (player == null || params == null) {
            return "";
        }
        if (params.equalsIgnoreCase("level") || params.equalsIgnoreCase("lv")) {
            String raw = store.get("lv", player.getUniqueId() + "_level");
            if (raw == null || raw.isBlank()) {
                return "1";
            }
            try {
                int lv = Math.max(1, (int) Math.floor(Double.parseDouble(raw.trim())));
                return String.valueOf(lv);
            } catch (NumberFormatException ignored) {
                return "1";
            }
        }
        return null;
    }
}
