package vn.smp.sqlite;

import me.gypopo.economyshopgui.api.events.PostTransactionEvent;
import me.gypopo.economyshopgui.api.events.PreTransactionEvent;
import me.gypopo.economyshopgui.objects.ShopItem;
import me.gypopo.economyshopgui.util.Transaction;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.inventory.ItemStack;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class EconomyShopListener implements Listener {
    private final SqliteStore store;
    private final ShopUnlockManager unlockManager;
    private final DiscoveryListener discoveryListener;
    private final Set<UUID> bypassPlayers = ConcurrentHashMap.newKeySet();

    public EconomyShopListener(SqliteStore store, ShopUnlockManager unlockManager, DiscoveryListener discoveryListener) {
        this.store = store;
        this.unlockManager = unlockManager;
        this.discoveryListener = discoveryListener;
    }

    public boolean toggleBypass(UUID uuid) {
        if (bypassPlayers.contains(uuid)) {
            bypassPlayers.remove(uuid);
            return false;
        }
        bypassPlayers.add(uuid);
        return true;
    }

    public boolean isBypassing(Player p) {
        if (bypassPlayers.contains(p.getUniqueId())) {
            return true;
        }
        if (unlockManager.isAdminBypass() && (p.hasPermission("smpdb.admin") || p.hasPermission("eventmanager.admin"))) {
            return true;
        }
        return false;
    }

    public int getPlayerLevel(UUID uuid) {
        String raw = store.get("lv", uuid.toString() + "_level");
        if (raw == null || raw.isEmpty()) {
            return 1;
        }
        try {
            double d = Double.parseDouble(raw);
            return Math.max(1, (int) Math.floor(d));
        } catch (NumberFormatException ignored) {
            return 1;
        }
    }

    public String checkStatus(Player p, String matOrKey) {
        ShopUnlockManager.ResolvedRequirement req = unlockManager.resolveByKey(matOrKey);
        return checkStatus(p.getUniqueId(), req);
    }

    public String checkStatus(UUID uuid, ShopUnlockManager.ResolvedRequirement req) {
        boolean lvOk = getPlayerLevel(uuid) >= req.requiredLevel;
        boolean discOk = !req.requireDiscovered || discoveryListener.hasAnyDiscovered(uuid, req.requiredKeys);
        if (lvOk && discOk) {
            return "OK";
        }
        if (!lvOk && !discOk) {
            return "BOTH";
        }
        if (!lvOk) {
            return "LV";
        }
        return "DISC";
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onPreTransaction(PreTransactionEvent event) {
        if (!unlockManager.isEnabled()) {
            return;
        }
        Transaction.Type type = event.getTransactionType();
        if (type == null || type.getTransactionMode() != Transaction.Mode.BUY) {
            return;
        }
        Player p = event.getPlayer();
        if (p == null || isBypassing(p)) {
            return;
        }

        // Hỗ trợ cả giao dịch 1 item và nhiều item
        if (event.getShopItem() != null) {
            ItemStack target = event.getItemStack() != null ? event.getItemStack() : event.getShopItem().getItemToGive();
            if (target != null && !target.getType().isAir()) {
                if (!enforceUnlock(event, p, target.getType())) {
                    return;
                }
            }
        }
        Map<ShopItem, Integer> items = event.getItems();
        if (items != null && !items.isEmpty()) {
            for (ShopItem si : items.keySet()) {
                ItemStack target = si.getItemToGive();
                if (target != null && !target.getType().isAir()) {
                    if (!enforceUnlock(event, p, target.getType())) {
                        return;
                    }
                }
            }
        }
    }

    private boolean enforceUnlock(PreTransactionEvent event, Player p, Material mat) {
        UUID uuid = p.getUniqueId();
        ShopUnlockManager.ResolvedRequirement req = unlockManager.resolve(mat);
        int curLv = getPlayerLevel(uuid);
        boolean lvOk = curLv >= req.requiredLevel;
        boolean discOk = !req.requireDiscovered || discoveryListener.hasAnyDiscovered(uuid, req.requiredKeys);
        if (lvOk && discOk) {
            return true;
        }
        event.setCancelled(true);
        p.playSound(p.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.85f, 1.0f);
        p.sendMessage("§c§l[Mở Khóa Shop] §fChưa thể mua §e" + req.displayName + " §7(" + mat.name() + ")§f!");
        if (lvOk) {
            p.sendMessage("§a✔ §7Yêu cầu cấp độ: §fLV " + curLv + "/" + req.requiredLevel);
        } else {
            p.sendMessage("§c✖ §7Cần đạt §eLV " + req.requiredLevel + " §7(Hiện tại: §fLV " + curLv + "§7)");
        }
        if (req.requireDiscovered) {
            if (discOk) {
                p.sendMessage("§a✔ §7Đã từng kiếm được: §f" + req.primaryKeyLabel());
            } else {
                String label = req.primaryKeyLabel().equals(req.exactMaterialKey)
                        ? req.exactMaterialKey
                        : req.primaryKeyLabel() + " §7(hoặc §f" + req.exactMaterialKey + "§7)";
                p.sendMessage("§c✖ §7Cần từng kiếm được: §e" + label);
            }
        }
        p.sendMessage("§7Xem tiến độ mở khóa EconomyShop tại §a/shopcap§7.");
        return false;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPostTransaction(PostTransactionEvent event) {
        Transaction.Result res = event.getTransactionResult();
        if (res != Transaction.Result.SUCCESS && res != Transaction.Result.SUCCESS_COMMANDS_EXECUTED) {
            return;
        }
        Player p = event.getPlayer();
        if (p == null) {
            return;
        }
        UUID uuid = p.getUniqueId();
        Transaction.Type type = event.getTransactionType();
        if (type == null) {
            return;
        }
        Transaction.Mode mode = type.getTransactionMode();

        // Ghi nhận item đã từng kiếm được khi BÁN trong EconomyShopGUI (bỏ qua đồ từ /bian)
        if (mode == Transaction.Mode.SELL) {
            ItemStack sold = event.getItemStack();
            if (sold != null && !sold.getType().isAir() && !DiscoveryListener.isFromBian(sold)) {
                discoveryListener.markDiscovered(uuid, sold.getType());
            }
            Map<ShopItem, Integer> items = event.getItems();
            if (items != null) {
                for (ShopItem si : items.keySet()) {
                    ItemStack it = si.getItemToGive();
                    if (it != null && !it.getType().isAir() && !DiscoveryListener.isFromBian(it)) {
                        discoveryListener.markDiscovered(uuid, it.getType());
                    }
                }
            }
        }

        // Cộng điểm LV chờ xử lý cho Skript (level_shop.sk tự drain & áp dụng Bùa x2 LV)
        double price = event.getPrice();
        if (price > 0) {
            double rate = (mode == Transaction.Mode.SELL) ? unlockManager.getSellXpRate() : unlockManager.getBuyXpRate();
            double xpGain = Math.min(unlockManager.getMaxXpPerTransaction(), price * rate);
            if (xpGain >= 1.0) {
                addPendingLvXp(uuid, xpGain);
            }
            store.logEvent("eco_shop", p.getName(), mode.name() + " | " + Math.round(price) + "$");
        }
    }

    private void addPendingLvXp(UUID uuid, double amount) {
        String key = uuid.toString();
        double cur = 0.0;
        String raw = store.get("lv_pending", key);
        if (raw != null && !raw.isEmpty()) {
            try {
                cur = Double.parseDouble(raw);
            } catch (NumberFormatException ignored) {
            }
        }
        store.set("lv_pending", key, String.valueOf(Math.round(cur + amount)));
    }
}
