package vn.smp.sqlite;

import ch.njol.skript.Skript;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.ExpressionType;
import ch.njol.skript.lang.SkriptParser;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

public final class SmpSqlitePlugin extends JavaPlugin {
    private static SqliteStore store;
    private static CaucaStore caucaStore;
    private static TuiStore tuiStore;
    private static ShopUnlockManager unlockManager;
    private static DiscoveryListener discoveryListener;
    private static EconomyShopListener shopListener;

    public static SqliteStore getStore() {
        return store;
    }

    public static CaucaStore getCaucaStore() {
        return caucaStore;
    }

    public static TuiStore getTuiStore() {
        return tuiStore;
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
            caucaStore = new CaucaStore(store, getLogger());
            caucaStore.initTables();
            tuiStore = new TuiStore(store, getLogger());
            tuiStore.initTables();
            getLogger().info("SQLite database ready (incl. cauca_*, tui_mailbox, tui_virtual): " + dbFile.getAbsolutePath());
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

        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                new SmpPlaceholderExpansion(store, getPluginMeta().getVersion()).register();
                getLogger().info("Registered PlaceholderAPI expansion: %smp_level% / %smp_lv%");
            } catch (Throwable t) {
                getLogger().warning("Failed to register PlaceholderAPI expansion: " + t.getMessage());
            }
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
            // Cauca SQLite virtual bag / dex / stats syntax
            Skript.registerEffect(EffCaucaRecordCatch.class,
                    "record cauca catch for %player% species %string% tier %string% kg %number% price %number%");
            Skript.registerEffect(EffCaucaToggleLock.class,
                    "toggle cauca bag lock of %string% for %player%");
            Skript.registerEffect(EffCaucaClearTier.class,
                    "clear cauca bag tier %string% for %player%");
            Skript.registerEffect(EffCaucaAddEarned.class,
                    "add cauca earned %number% for %player%");
            Skript.registerEffect(EffCaucaAddChallengeWin.class,
                    "add cauca challenge win for %player% earned %number%");
            Skript.registerExpression(ExprCaucaBagQty.class, Number.class, ExpressionType.COMBINED,
                    "cauca bag qty of %string% for %player%");
            Skript.registerExpression(ExprCaucaBagValue.class, Number.class, ExpressionType.COMBINED,
                    "cauca bag value of %string% for %player%");
            Skript.registerExpression(ExprCaucaBagLocked.class, Boolean.class, ExpressionType.COMBINED,
                    "cauca bag locked of %string% for %player%");
            Skript.registerExpression(ExprCaucaDexCount.class, Number.class, ExpressionType.COMBINED,
                    "cauca dex count of %string% tier %string% for %player%");
            Skript.registerExpression(ExprCaucaDexBestKg.class, Number.class, ExpressionType.COMBINED,
                    "cauca dex best kg of %string% tier %string% for %player%");
            Skript.registerExpression(ExprCaucaDexDiscoveredTotal.class, Number.class, ExpressionType.COMBINED,
                    "cauca dex discovered total for %player%");
            Skript.registerExpression(ExprCaucaStatsTotalRare.class, Number.class, ExpressionType.COMBINED,
                    "cauca stats total rare for %player%");
            Skript.registerExpression(ExprCaucaStatsTotalMoney.class, Number.class, ExpressionType.COMBINED,
                    "cauca stats total money for %player%");
            Skript.registerExpression(ExprCaucaStatsBestKg.class, Number.class, ExpressionType.COMBINED,
                    "cauca stats best kg for %player%");
            Skript.registerExpression(ExprCaucaStatsBestSpecies.class, String.class, ExpressionType.COMBINED,
                    "cauca stats best species for %player%");
            Skript.registerExpression(ExprCaucaStatsChallengeWins.class, Number.class, ExpressionType.COMBINED,
                    "cauca stats challenge wins for %player%");
            // Tui (1-way mailbox & virtual items) SQLite syntax
            Skript.registerEffect(EffTuiStoreMailbox.class,
                    "store tui mailbox item %itemstack% for %player% source %string%");
            Skript.registerEffect(EffTuiAddVirtual.class,
                    "add tui virtual %string% amount %number% for %player%");
            Skript.registerEffect(EffTuiSetVirtual.class,
                    "set tui virtual %string% amount %number% for %player%");
            Skript.registerExpression(ExprTuiMailboxCount.class, Number.class, ExpressionType.COMBINED,
                    "tui mailbox count for %player%");
            Skript.registerExpression(ExprTuiMailboxIds.class, Number.class, ExpressionType.COMBINED,
                    "tui mailbox ids page %number% size %number% for %player%");
            Skript.registerExpression(ExprTuiMailboxItem.class, ItemStack.class, ExpressionType.COMBINED,
                    "tui mailbox item id %number% for %player%");
            Skript.registerExpression(ExprTuiMailboxSource.class, String.class, ExpressionType.COMBINED,
                    "tui mailbox source id %number% for %player%");
            Skript.registerExpression(ExprTuiClaimMailbox.class, String.class, ExpressionType.COMBINED,
                    "claim tui mailbox id %number% for %player%");
            Skript.registerExpression(ExprTuiClaimAllMailbox.class, Number.class, ExpressionType.COMBINED,
                    "claim all tui mailbox for %player%");
            Skript.registerExpression(ExprTuiVirtualQty.class, Number.class, ExpressionType.COMBINED,
                    "tui virtual qty of %string% for %player%");
            Skript.registerExpression(ExprTuiVirtualKeys.class, String.class, ExpressionType.COMBINED,
                    "tui virtual keys for %player%");
            Skript.registerExpression(ExprTuiConsumeVirtual.class, Boolean.class, ExpressionType.COMBINED,
                    "consume tui virtual %string% amount %number% for %player%");
            Skript.registerExpression(ExprTuiCanFit.class, Boolean.class, ExpressionType.COMBINED,
                    "tui can fit %itemstack% for %player%");
            Skript.registerExpression(ExprResetSqlitePlayer.class, Number.class, ExpressionType.COMBINED,
                    "reset sqlite player uuid %string%");
            Skript.registerExpression(ExprDeleteSqliteLogs.class, Number.class, ExpressionType.COMBINED,
                    "delete sqlite logs for %string%");
            getLogger().info("Registered Skript SQLite + EconomyShopGUI unlock + Cauca + Tui syntax successfully.");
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
        if (sub.equals("tui")) {
            sender.sendMessage("§b[SmpSqliteDB] §7Tui tables — §etui_mailbox: §f" + tuiStore.countRows("tui_mailbox")
                    + " §7| §etui_virtual: §f" + tuiStore.countRows("tui_virtual"));
            return true;
        }
        if (sub.equals("cauca")) {
            sender.sendMessage("§b[SmpSqliteDB] §7Cauca tables — §ecauca_bag: §f" + caucaStore.countRows("cauca_bag")
                    + " §7| §ecauca_dex: §f" + caucaStore.countRows("cauca_dex")
                    + " §7| §ecauca_stats: §f" + caucaStore.countRows("cauca_stats"));
            return true;
        }
        if (sub.equals("resetplayer") && args.length >= 2) {
            String targetArg = args[1];
            UUID targetUuid = null;
            String targetName = targetArg;
            try {
                targetUuid = UUID.fromString(targetArg);
                OfflinePlayer op = Bukkit.getOfflinePlayer(targetUuid);
                if (op.getName() != null) {
                    targetName = op.getName();
                }
            } catch (IllegalArgumentException ignored) {
                Player online = Bukkit.getPlayerExact(targetArg);
                if (online != null) {
                    targetUuid = online.getUniqueId();
                    targetName = online.getName();
                } else {
                    OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(targetArg);
                    if (cached != null) {
                        targetUuid = cached.getUniqueId();
                        targetName = cached.getName() != null ? cached.getName() : targetArg;
                    }
                }
            }
            if (targetUuid == null) {
                sender.sendMessage("§c[SmpSqliteDB] Không tìm thấy UUID của player: §f" + targetArg);
                return true;
            }
            boolean confirmed = false;
            boolean deleteLogs = false;
            for (int i = 2; i < args.length; i++) {
                if (args[i].equalsIgnoreCase("confirm") || args[i].equalsIgnoreCase("xacnhan")) {
                    confirmed = true;
                } else if (args[i].equalsIgnoreCase("logs")) {
                    deleteLogs = true;
                }
            }
            if (!confirmed) {
                sender.sendMessage("§e[SmpSqliteDB] §cCảnh báo: §fThao tác này sẽ xóa toàn bộ dữ liệu SQLite của §e"
                        + targetName + " §7(" + targetUuid + ")§f.");
                sender.sendMessage("§eXác nhận bằng: §a/smpdb resetplayer " + targetName + " confirm"
                        + " §7(thêm §elogs §7nếu muốn xóa luôn lịch sử event_log)");
                return true;
            }
            int removed = resetAllSqliteForPlayer(targetUuid);
            int removedLogs = deleteLogs ? store.deletePlayerLogs(targetName) : 0;
            store.logEvent("admin_reset", sender.getName(),
                    "Reset SQLite player " + targetName + " (" + targetUuid + "): rows=" + removed + ", logs=" + removedLogs);
            sender.sendMessage("§6[SmpSqliteDB] §aĐã xóa SQLite của §e" + targetName
                    + " §7(" + targetUuid + ")§a: §e" + removed + " §adòng dữ liệu"
                    + (deleteLogs ? " §7(+ §e" + removedLogs + " §7log)" : "") + "§a.");
            sender.sendMessage("§7Gợi ý: dùng §e/resetplayer " + targetName + " confirm §7(hoặc thêm §efull§7) để xóa cả biến Skript và dữ liệu nhân vật.");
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
        sender.sendMessage("§e/smpdb status | count [ns] | get <ns> <k> | set <ns> <k> <v> | del <ns> <k> | keys <ns> | logs [n] | resetplayer <tên|uuid> [confirm] [logs] | shopreload | shopbypass | shopcheck <material>");
        return true;
    }

    public static int resetAllSqliteForPlayer(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        String u = uuid.toString();
        int total = 0;
        if (store != null) {
            total += store.deletePlayerKv(u);
        }
        if (caucaStore != null) {
            total += caucaStore.deletePlayerData(u);
        }
        if (tuiStore != null) {
            total += tuiStore.deletePlayerData(u);
        }
        if (discoveryListener != null) {
            discoveryListener.unloadPlayer(uuid);
        }
        return total;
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

    // ==================== CAUCA SKRIPT SYNTAX ====================
    public static final class EffCaucaRecordCatch extends Effect {
        private Expression<Player> playerExpr;
        private Expression<String> speciesExpr;
        private Expression<String> tierExpr;
        private Expression<Number> kgExpr;
        private Expression<Number> priceExpr;

        @Override
        protected void execute(Event event) {
            if (caucaStore == null) return;
            Player p = playerExpr.getSingle(event);
            String sp = speciesExpr.getSingle(event);
            String tr = tierExpr.getSingle(event);
            Number kg = kgExpr.getSingle(event);
            Number pr = priceExpr.getSingle(event);
            if (p != null && sp != null && tr != null && kg != null && pr != null) {
                caucaStore.recordCatch(p.getUniqueId(), p.getName(), sp, tr, kg.doubleValue(), pr.longValue());
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "record cauca catch";
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int matchedPattern, Kleenean isDelayed, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            speciesExpr = (Expression<String>) e[1];
            tierExpr = (Expression<String>) e[2];
            kgExpr = (Expression<Number>) e[3];
            priceExpr = (Expression<Number>) e[4];
            return true;
        }
    }

    public static final class EffCaucaToggleLock extends Effect {
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected void execute(Event event) {
            if (caucaStore == null) return;
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tr != null && p != null) {
                caucaStore.toggleBagLock(p.getUniqueId(), tr);
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "toggle cauca bag lock";
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int matchedPattern, Kleenean isDelayed, SkriptParser.ParseResult pr) {
            tierExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class EffCaucaClearTier extends Effect {
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected void execute(Event event) {
            if (caucaStore == null) return;
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tr != null && p != null) {
                caucaStore.clearBagTier(p.getUniqueId(), tr);
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "clear cauca bag tier";
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int matchedPattern, Kleenean isDelayed, SkriptParser.ParseResult pr) {
            tierExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class EffCaucaAddEarned extends Effect {
        private Expression<Number> amtExpr;
        private Expression<Player> playerExpr;

        @Override
        protected void execute(Event event) {
            if (caucaStore == null) return;
            Number amt = amtExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (amt != null && p != null) {
                caucaStore.addEarned(p.getUniqueId(), p.getName(), amt.longValue());
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "add cauca earned";
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int matchedPattern, Kleenean isDelayed, SkriptParser.ParseResult pr) {
            amtExpr = (Expression<Number>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class EffCaucaAddChallengeWin extends Effect {
        private Expression<Player> playerExpr;
        private Expression<Number> amtExpr;

        @Override
        protected void execute(Event event) {
            if (caucaStore == null) return;
            Player p = playerExpr.getSingle(event);
            Number amt = amtExpr.getSingle(event);
            if (p != null && amt != null) {
                caucaStore.addChallengeWin(p.getUniqueId(), p.getName(), amt.longValue());
            }
        }

        @Override
        public String toString(Event event, boolean debug) {
            return "add cauca challenge win";
        }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int matchedPattern, Kleenean isDelayed, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            amtExpr = (Expression<Number>) e[1];
            return true;
        }
    }

    public static final class ExprCaucaBagQty extends SimpleExpression<Number> {
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || tr == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getBagQty(p.getUniqueId(), tr)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca bag qty"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            tierExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprCaucaBagValue extends SimpleExpression<Number> {
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || tr == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getBagValue(p.getUniqueId(), tr)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca bag value"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            tierExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprCaucaBagLocked extends SimpleExpression<Boolean> {
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Boolean[] get(Event event) {
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || tr == null || p == null) return new Boolean[]{false};
            return new Boolean[]{caucaStore.isBagLocked(p.getUniqueId(), tr)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Boolean> getReturnType() { return Boolean.class; }
        @Override public String toString(Event e, boolean d) { return "cauca bag locked"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            tierExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprCaucaDexCount extends SimpleExpression<Number> {
        private Expression<String> spExpr;
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            String sp = spExpr.getSingle(event);
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || sp == null || tr == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getDexCount(p.getUniqueId(), sp, tr)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca dex count"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            spExpr = (Expression<String>) e[0];
            tierExpr = (Expression<String>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class ExprCaucaDexBestKg extends SimpleExpression<Number> {
        private Expression<String> spExpr;
        private Expression<String> tierExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            String sp = spExpr.getSingle(event);
            String tr = tierExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || sp == null || tr == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getDexBestKg(p.getUniqueId(), sp, tr)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca dex best kg"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            spExpr = (Expression<String>) e[0];
            tierExpr = (Expression<String>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class ExprCaucaDexDiscoveredTotal extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getDexDiscoveredTotal(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca dex discovered total"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprCaucaStatsTotalRare extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getTotalRare(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca stats total rare"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprCaucaStatsTotalMoney extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getTotalMoney(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca stats total money"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprCaucaStatsBestKg extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getBestKg(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca stats best kg"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprCaucaStatsBestSpecies extends SimpleExpression<String> {
        private Expression<Player> playerExpr;

        @Override
        protected String[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new String[0];
            return new String[]{caucaStore.getBestSpecies(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends String> getReturnType() { return String.class; }
        @Override public String toString(Event e, boolean d) { return "cauca stats best species"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprCaucaStatsChallengeWins extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (caucaStore == null || p == null) return new Number[0];
            return new Number[]{caucaStore.getChallengeWins(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "cauca stats challenge wins"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    // ==================== TUI SKRIPT SYNTAX ====================
    public static final class EffTuiStoreMailbox extends Effect {
        private Expression<ItemStack> itemExpr;
        private Expression<Player> playerExpr;
        private Expression<String> sourceExpr;

        @Override
        protected void execute(Event event) {
            if (tuiStore == null) return;
            ItemStack it = itemExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            String src = sourceExpr.getSingle(event);
            if (it != null && p != null) {
                tuiStore.addMailboxItem(p.getUniqueId(), it, src);
            }
        }

        @Override public String toString(Event e, boolean d) { return "store tui mailbox item"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            itemExpr = (Expression<ItemStack>) e[0];
            playerExpr = (Expression<Player>) e[1];
            sourceExpr = (Expression<String>) e[2];
            return true;
        }
    }

    public static final class EffTuiAddVirtual extends Effect {
        private Expression<String> keyExpr;
        private Expression<Number> amtExpr;
        private Expression<Player> playerExpr;

        @Override
        protected void execute(Event event) {
            if (tuiStore == null) return;
            String k = keyExpr.getSingle(event);
            Number amt = amtExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (k != null && amt != null && p != null) {
                tuiStore.addVirtualQty(p.getUniqueId(), k, amt.longValue());
            }
        }

        @Override public String toString(Event e, boolean d) { return "add tui virtual"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            keyExpr = (Expression<String>) e[0];
            amtExpr = (Expression<Number>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class EffTuiSetVirtual extends Effect {
        private Expression<String> keyExpr;
        private Expression<Number> amtExpr;
        private Expression<Player> playerExpr;

        @Override
        protected void execute(Event event) {
            if (tuiStore == null) return;
            String k = keyExpr.getSingle(event);
            Number amt = amtExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (k != null && amt != null && p != null) {
                tuiStore.setVirtualQty(p.getUniqueId(), k, amt.longValue());
            }
        }

        @Override public String toString(Event e, boolean d) { return "set tui virtual"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            keyExpr = (Expression<String>) e[0];
            amtExpr = (Expression<Number>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class ExprTuiMailboxCount extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || p == null) return new Number[]{0};
            return new Number[]{tuiStore.countMailbox(p.getUniqueId())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "tui mailbox count"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprTuiMailboxIds extends SimpleExpression<Number> {
        private Expression<Number> pageExpr;
        private Expression<Number> sizeExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Number pg = pageExpr.getSingle(event);
            Number sz = sizeExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || p == null) return new Number[0];
            return tuiStore.getMailboxIds(p.getUniqueId(), pg == null ? 1 : pg.intValue(), sz == null ? 27 : sz.intValue());
        }

        @Override public boolean isSingle() { return false; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "tui mailbox ids"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            pageExpr = (Expression<Number>) e[0];
            sizeExpr = (Expression<Number>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class ExprTuiMailboxItem extends SimpleExpression<ItemStack> {
        private Expression<Number> idExpr;
        private Expression<Player> playerExpr;

        @Override
        protected ItemStack[] get(Event event) {
            Number id = idExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || id == null || p == null) return new ItemStack[0];
            ItemStack it = tuiStore.getMailboxItem(p.getUniqueId(), id.longValue());
            return it == null ? new ItemStack[0] : new ItemStack[]{it};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends ItemStack> getReturnType() { return ItemStack.class; }
        @Override public String toString(Event e, boolean d) { return "tui mailbox item"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            idExpr = (Expression<Number>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprTuiMailboxSource extends SimpleExpression<String> {
        private Expression<Number> idExpr;
        private Expression<Player> playerExpr;

        @Override
        protected String[] get(Event event) {
            Number id = idExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || id == null || p == null) return new String[0];
            return new String[]{tuiStore.getMailboxSource(p.getUniqueId(), id.longValue())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends String> getReturnType() { return String.class; }
        @Override public String toString(Event e, boolean d) { return "tui mailbox source"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            idExpr = (Expression<Number>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprTuiClaimMailbox extends SimpleExpression<String> {
        private Expression<Number> idExpr;
        private Expression<Player> playerExpr;

        @Override
        protected String[] get(Event event) {
            Number id = idExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || id == null || p == null) return new String[]{"MISSING"};
            return new String[]{tuiStore.claimMailboxItem(p, id.longValue())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends String> getReturnType() { return String.class; }
        @Override public String toString(Event e, boolean d) { return "claim tui mailbox"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            idExpr = (Expression<Number>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprTuiClaimAllMailbox extends SimpleExpression<Number> {
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || p == null) return new Number[]{0};
            return new Number[]{tuiStore.claimAllMailbox(p)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "claim all tui mailbox"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprTuiVirtualQty extends SimpleExpression<Number> {
        private Expression<String> keyExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Number[] get(Event event) {
            String k = keyExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || k == null || p == null) return new Number[]{0};
            return new Number[]{tuiStore.getVirtualQty(p.getUniqueId(), k)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "tui virtual qty"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            keyExpr = (Expression<String>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprTuiVirtualKeys extends SimpleExpression<String> {
        private Expression<Player> playerExpr;

        @Override
        protected String[] get(Event event) {
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || p == null) return new String[0];
            return tuiStore.listVirtualKeys(p.getUniqueId());
        }

        @Override public boolean isSingle() { return false; }
        @Override public Class<? extends String> getReturnType() { return String.class; }
        @Override public String toString(Event e, boolean d) { return "tui virtual keys"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            playerExpr = (Expression<Player>) e[0];
            return true;
        }
    }

    public static final class ExprTuiConsumeVirtual extends SimpleExpression<Boolean> {
        private Expression<String> keyExpr;
        private Expression<Number> amtExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Boolean[] get(Event event) {
            String k = keyExpr.getSingle(event);
            Number amt = amtExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (tuiStore == null || k == null || amt == null || p == null) return new Boolean[]{false};
            return new Boolean[]{tuiStore.consumeVirtualQty(p.getUniqueId(), k, amt.longValue())};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Boolean> getReturnType() { return Boolean.class; }
        @Override public String toString(Event e, boolean d) { return "consume tui virtual"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            keyExpr = (Expression<String>) e[0];
            amtExpr = (Expression<Number>) e[1];
            playerExpr = (Expression<Player>) e[2];
            return true;
        }
    }

    public static final class ExprTuiCanFit extends SimpleExpression<Boolean> {
        private Expression<ItemStack> itemExpr;
        private Expression<Player> playerExpr;

        @Override
        protected Boolean[] get(Event event) {
            ItemStack it = itemExpr.getSingle(event);
            Player p = playerExpr.getSingle(event);
            if (it == null || p == null) return new Boolean[]{false};
            return new Boolean[]{TuiStore.canFitItem(p, it)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Boolean> getReturnType() { return Boolean.class; }
        @Override public String toString(Event e, boolean d) { return "tui can fit"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            itemExpr = (Expression<ItemStack>) e[0];
            playerExpr = (Expression<Player>) e[1];
            return true;
        }
    }

    public static final class ExprResetSqlitePlayer extends SimpleExpression<Number> {
        private Expression<String> uuidExpr;

        @Override
        protected Number[] get(Event event) {
            String raw = uuidExpr.getSingle(event);
            if (raw == null || raw.isBlank()) {
                return new Number[]{0};
            }
            try {
                UUID u = UUID.fromString(raw.trim());
                return new Number[]{resetAllSqliteForPlayer(u)};
            } catch (IllegalArgumentException e) {
                return new Number[]{0};
            }
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "reset sqlite player"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            uuidExpr = (Expression<String>) e[0];
            return true;
        }
    }

    public static final class ExprDeleteSqliteLogs extends SimpleExpression<Number> {
        private Expression<String> nameExpr;

        @Override
        protected Number[] get(Event event) {
            String name = nameExpr.getSingle(event);
            if (store == null || name == null || name.isBlank()) {
                return new Number[]{0};
            }
            return new Number[]{store.deletePlayerLogs(name)};
        }

        @Override public boolean isSingle() { return true; }
        @Override public Class<? extends Number> getReturnType() { return Number.class; }
        @Override public String toString(Event e, boolean d) { return "delete sqlite logs"; }

        @SuppressWarnings("unchecked")
        @Override
        public boolean init(Expression<?>[] e, int m, Kleenean del, SkriptParser.ParseResult pr) {
            nameExpr = (Expression<String>) e[0];
            return true;
        }
    }
}
