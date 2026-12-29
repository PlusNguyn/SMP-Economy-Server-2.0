package vn.smp.sqlite;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;

public final class SmpSqlitePlugin extends JavaPlugin {
    private static SqliteStore store;
    private static ShopUnlockManager unlockManager;
    private static DiscoveryListener discoveryListener;
    private static EconomyShopListener shopListener;

    public static SqliteStore getStore() {
        return store;
    }

    public static ShopUnlockManager getUnlockManager() {
        return unlockManager;
    }

    public static DiscoveryListener getDiscoveryListener() {
        return discoveryListener;
    }

    public static EconomyShopListener getShopListener() {
        return shopListener;
    }

    @Override
    public void onEnable() {
        File dbFile = new File(getDataFolder(), "smp_data.db");
        store = new SqliteStore(dbFile, getLogger());
        try {
            store.open();
            getLogger().info("SQLite database ready: " + dbFile.getAbsolutePath());
        } catch (SQLException e) {
            getLogger().severe("Failed to open SQLite database: " + e.getMessage());
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        unlockManager = new ShopUnlockManager(getDataFolder(), getLogger());
        unlockManager.load();

        discoveryListener = new DiscoveryListener(store);
        getServer().getPluginManager().registerEvents(discoveryListener, this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            discoveryListener.loadPlayer(p.getUniqueId());
            discoveryListener.scanInventory(p);
        }

        shopListener = new EconomyShopListener(store, unlockManager, discoveryListener);
        if (getServer().getPluginManager().getPlugin("EconomyShopGUI") != null) {
            getServer().getPluginManager().registerEvents(shopListener, this);
            getLogger().info("Hooked EconomyShopGUI PreTransactionEvent / PostTransactionEvent for dual shop unlocks.");
        } else {
            getLogger().warning("EconomyShopGUI not found — shop unlock listener not registered.");
        }

        try {
            Skript.registerAddon(this);
            Skript.registerExpression(ExprSqliteGet.class, String.class, ExpressionType.COMBINED,
                    "sqlite value %string% in %string%");
            Skript.registerExpression(ExprSqliteKeys.class, String.class, ExpressionType.COMBINED,
                    "sqlite keys in %string%");
            Skript.registerExpression(ExprShopUnlockStatus.class, String.class, ExpressionType.COMBINED,
                    "shop unlock status of %string% for %player%");
            Skript.registerExpression(ExprShopUnlockReqLv.class, Number.class, ExpressionType.COMBINED,
                    "shop unlock req level of %string%");
            Skript.registerExpression(ExprShopUnlockSetName.class, String.class, ExpressionType.COMBINED,
                    "shop unlock set name of %string%");
            Skript.registerExpression(ExprShopUnlockReqKey.class, String.class, ExpressionType.COMBINED,
                    "shop unlock req key of %string%");
            Skript.registerExpression(ExprPlayerDiscCount.class, Number.class, ExpressionType.COMBINED,
                    "discovered count of %player%");
            Skript.registerEffect(EffSqliteSet.class,
                    "set sqlite value %string% in %string% to %string%");
            Skript.registerEffect(EffSqliteDelete.class,
                    "delete sqlite value %string% in %string%");
            Skript.registerEffect(EffSqliteLog.class,
                    "log sqlite event %string% actor %string% detail %string%");
            getLogger().info("Registered Skript SQLite + EconomyShopGUI unlock syntax successfully.");
        } catch (Exception e) {
            getLogger().severe("Failed to register Skript syntax: " + e.getMessage());
        }
    }

    @Override
    public void onDisable() {
        if (store != null) {
            store.close();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("smpdb.admin") && !sender.hasPermission("eventmanager.admin")) {
            sender.sendMessage("§cBạn không có quyền sử dụng /smpdb.");
            return true;
        }
        if (args.length == 0 || args[0].equalsIgnoreCase("status")) {
            int total = store.countKeys("");
            int logs = store.countLogs();
            long bytes = store.getDbFile().exists() ? store.getDbFile().length() : 0L;
            boolean esgHooked = getServer().getPluginManager().getPlugin("EconomyShopGUI") != null;
            sender.sendMessage("§6[SmpSqliteDB] §aOnline §7| File: §f" + store.getDbFile().getName()
                    + " §7(" + bytes + " bytes) | Keys: §e" + total + " §7| Logs: §e" + logs
                    + " §7| EconomyShopGUI: " + (esgHooked ? "§aHooked" : "§cMissing")
                    + " §7| Sets: §e" + unlockManager.getRules().size());
            return true;
        }
        String sub = args[0].toLowerCase();
        if (sub.equals("shopreload")) {
            unlockManager.load();
            sender.sendMessage("§6[SmpSqliteDB] §aĐã nạp lại shop_unlocks.yml (" + unlockManager.getRules().size() + " bộ item).");
            return true;
        }
        if (sub.equals("shopbypass") && sender instanceof Player p) {
            boolean on = shopListener.toggleBypass(p.getUniqueId());
            sender.sendMessage("§6[SmpSqliteDB] §7Bypass khóa EconomyShopGUI: " + (on ? "§aBẬT" : "§cTẮT"));
            return true;
        }
        if (sub.equals("shopcheck") && args.length >= 2) {
            ShopUnlockManager.ResolvedRequirement req = unlockManager.resolveByKey(args[1]);
            sender.sendMessage("§6[ShopCheck] §f" + args[1] + " §7→ Bộ: §e" + req.displayName
                    + " §7(" + req.setId + ") | Yêu cầu: §aLV " + req.requiredLevel
                    + " §7| Kiếm: §f" + String.join(", ", req.requiredKeys));
            if (sender instanceof Player p) {
                String st = shopListener.checkStatus(p.getUniqueId(), req);
                sender.sendMessage("§6[ShopCheck] §7Trạng thái của bạn: §e" + st + " §7(LV " + shopListener.getPlayerLevel(p.getUniqueId()) + ")");
            }
            return true;
        }
        if (sub.equals("count")) {
            String ns = args.length >= 2 ? args[1] : "";
            sender.sendMessage("§6[SmpSqliteDB] §7Keys (" + (ns.isEmpty() ? "ALL" : ns) + "): §e" + store.countKeys(ns));
            return true;
        }
        if (sub.equals("get") && args.length >= 3) {
            String val = store.get(args[1], args[2]);
            sender.sendMessage("§6[SmpSqliteDB] §f" + args[1] + ":" + args[2] + " §7= §a" + (val == null ? "<null>" : val));
            return true;
        }
        if (sub.equals("set") && args.length >= 4) {
            String val = String.join(" ", Arrays.copyOfRange(args, 3, args.length));
            store.set(args[1], args[2], val);
            sender.sendMessage("§6[SmpSqliteDB] §aSaved §f" + args[1] + ":" + args[2] + " §7= §e" + val);
            return true;
        }
        if (sub.equals("del") && args.length >= 3) {
            store.delete(args[1], args[2]);
            sender.sendMessage("§6[SmpSqliteDB] §eDeleted §f" + args[1] + ":" + args[2]);
            return true;
        }
        if (sub.equals("keys") && args.length >= 2) {
            String[] ks = store.keys(args[1]);
            sender.sendMessage("§6[SmpSqliteDB] §7Keys in §f" + args[1] + " §7(" + ks.length + "): §e"
                    + String.join(", ", Arrays.copyOf(ks, Math.min(ks.length, 30))));
            return true;
        }
        if (sub.equals("logs")) {
            int limit = 10;
            if (args.length >= 2) {
                try {
                    limit = Integer.parseInt(args[1]);
                } catch (NumberFormatException ignored) {
                }
            }
            List<String> lines = store.recentLogs(limit);
            sender.sendMessage("§6[SmpSqliteDB] §7Recent logs (" + lines.size() + "):");
            for (String line : lines) {
                sender.sendMessage("§7" + line);
            }
            return true;
        }
        sender.sendMessage("§e/smpdb status | count [ns] | get <ns> <k> | set <ns> <k> <v> | del <ns> <k> | keys <ns> | logs [n] | shopreload | shopbypass | shopcheck <material>");
        return true;
    }

    public static final class ExprSqliteGet extends SimpleExpression<String> {
        private Expression<String> keyExpr;
        private Expression<String> nsExpr;

        @Override
        protected String[] get(Event event) {
            String k = keyExpr.getSingle(event);
            String ns = nsExpr.getSingle(event);
            if (k == null || ns == null || store == null) {
                return new String[0];
            }
            String v = store.get(ns, k);
            return v == null ? new String[0] : new String[]{v};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "sqlite value " + keyExpr.toString(event, debug) + " in " + nsExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            keyExpr = (Expression<String>) expressions[0];
            nsExpr = (Expression<String>) expressions[1];
            return true;
        }
    }

    public static final class ExprSqliteKeys extends SimpleExpression<String> {
        private Expression<String> nsExpr;

        @Override
        protected String[] get(Event event) {
            String ns = nsExpr.getSingle(event);
            if (ns == null || store == null) {
                return new String[0];
            }
            return store.keys(ns);
        }

        @Override
        public boolean isSingle() {
            return false;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "sqlite keys in " + nsExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            nsExpr = (Expression<String>) expressions[0];
            return true;
        }
    }

    public static final class ExprShopUnlockStatus extends SimpleExpression<String> {
        private Expression<String> itemExpr;
        private Expression<Player> playerExpr;

        @Override
        protected String[] get(Event event) {
            String key = itemExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (key == null || p == null || shopListener == null) {
                return new String[0];
            }
            return new String[]{shopListener.checkStatus(p, key)};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "shop unlock status of " + itemExpr.toString(event, debug) + " for " + playerExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            itemExpr = (Expression<String>) expressions[0];
            playerExpr = (Expression<Player>) expressions[1];
            return true;
        }
    }

    public static final class ExprShopUnlockReqLv extends SimpleExpression<Number> {
        private Expression<String> itemExpr;

        @Override
        protected Number[] get(Event event) {
            String key = itemExpr.getSingle(event);
            if (key == null || unlockManager == null) {
                return new Number[0];
            }
            return new Number[]{unlockManager.resolveByKey(key).requiredLevel};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends Number> getReturnType() {
            return Number.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "shop unlock req level of " + itemExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            itemExpr = (Expression<String>) expressions[0];
            return true;
        }
    }

    public static final class ExprShopUnlockSetName extends SimpleExpression<String> {
        private Expression<String> itemExpr;

        @Override
        protected String[] get(Event event) {
            String key = itemExpr.getSingle(event);
            if (key == null || unlockManager == null) {
                return new String[0];
            }
            return new String[]{unlockManager.resolveByKey(key).displayName};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "shop unlock set name of " + itemExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            itemExpr = (Expression<String>) expressions[0];
            return true;
        }
    }

    public static final class ExprShopUnlockReqKey extends SimpleExpression<String> {
        private Expression<String> itemExpr;

        @Override
        protected String[] get(Event event) {
            String key = itemExpr.getSingle(event);
            if (key == null || unlockManager == null) {
                return new String[0];
            }
            return new String[]{unlockManager.resolveByKey(key).primaryKeyLabel()};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends String> getReturnType() {
            return String.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "shop unlock req key of " + itemExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            itemExpr = (Expression<String>) expressions[0];
            return true;
        }
    }

    public static final class ExprPlayerDiscCount extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (p == null || discoveryListener == null) {
                return new Number[0];
            }
            return new Number[]{discoveryListener.countDiscovered(p.getUniqueId())};
        }

        @Override
        public boolean isSingle() {
            return true;
        }

        @Override
        public Class<? extends Number> getReturnType() {
            return Number.class;
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "discovered count of " + playerExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            playerExpr = (Expression<Player>) expressions[0];
            return true;
        }
    }

    public static final class EffSqliteSet extends Effect {
        private Expression<String> keyExpr;
        private Expression<String> nsExpr;
        private Expression<String> valExpr;

        @Override
        protected void execute(Event event) {
            String k = keyExpr.getSingle(event);
            String ns = nsExpr.getSingle(event);
            String v = valExpr.getSingle(event);
            if (k != null && ns != null && store != null) {
                store.set(ns, k, v);
                if (discoveryListener != null && ns.startsWith("disc_") && "1".equals(v)) {
                    try {
                        discoveryListener.markDiscoveredKey(java.util.UUID.fromString(ns.substring(5)), k);
                    } catch (IllegalArgumentException ignored) {
                    }
                }
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "set sqlite value " + keyExpr.toString(event, debug) + " in " + nsExpr.toString(event, debug)
                    + " to " + valExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            keyExpr = (Expression<String>) expressions[0];
            nsExpr = (Expression<String>) expressions[1];
            valExpr = (Expression<String>) expressions[2];
            return true;
        }
    }

    public static final class EffSqliteDelete extends Effect {
        private Expression<String> keyExpr;
        private Expression<String> nsExpr;

        @Override
        protected void execute(Event event) {
            String k = keyExpr.getSingle(event);
            String ns = nsExpr.getSingle(event);
            if (k != null && ns != null && store != null) {
                store.delete(ns, k);
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "delete sqlite value " + keyExpr.toString(event, debug) + " in " + nsExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            keyExpr = (Expression<String>) expressions[0];
            nsExpr = (Expression<String>) expressions[1];
            return true;
        }
    }

    public static final class EffSqliteLog extends Effect {
        private Expression<String> catExpr;
        private Expression<String> actorExpr;
        private Expression<String> detailExpr;

        @Override
        protected void execute(Event event) {
            if (store == null) {
                return;
            }
            String cat = catExpr.getSingle(event);
            String actor = actorExpr.getSingle(event);
            String detail = detailExpr.getSingle(event);
            store.logEvent(cat, actor, detail);
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "log sqlite event " + catExpr.toString(event, debug);
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed,
                            SkriptParser.ParseResult parseResult) {
            catExpr = (Expression<String>) expressions[0];
            actorExpr = (Expression<String>) expressions[1];
            detailExpr = (Expression<String>) expressions[2];
            return true;
        }
    }
}
