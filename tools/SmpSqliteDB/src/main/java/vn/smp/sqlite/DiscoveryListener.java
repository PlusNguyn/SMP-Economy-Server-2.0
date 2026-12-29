package vn.smp.sqlite;

import org.bukkit.Material;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DiscoveryListener implements Listener {
    private final SqliteStore store;
    private final ConcurrentHashMap<UUID, Set<String>> cache = new ConcurrentHashMap<>();

    public DiscoveryListener(SqliteStore store) {
        this.store = store;
    }

    private String ns(UUID uuid) {
        return "disc_" + uuid.toString();
    }

    public Set<String> loadPlayer(UUID uuid) {
        return cache.computeIfAbsent(uuid, u -> {
            Set<String> set = ConcurrentHashMap.newKeySet();
            String[] keys = store.keys(ns(u));
            for (String k : keys) {
                set.add(k.toLowerCase(Locale.ROOT));
            }
            return set;
        });
    }

    public void unloadPlayer(UUID uuid) {
        cache.remove(uuid);
    }

    public void markDiscovered(UUID uuid, Material mat) {
        if (uuid == null || mat == null || mat.isAir()) {
            return;
        }
        String key = mat.name().toLowerCase(Locale.ROOT);
        markDiscoveredKey(uuid, key);
    }

    public void markDiscoveredKey(UUID uuid, String rawKey) {
        if (uuid == null || rawKey == null) {
            return;
        }
        String key = rawKey.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
        if (key.isEmpty() || key.equals("air")) {
            return;
        }
        Set<String> set = loadPlayer(uuid);
        if (set.add(key)) {
            store.set(ns(uuid), key, "1");
        }
    }

    public boolean hasDiscovered(UUID uuid, String rawKey) {
        if (uuid == null || rawKey == null) {
            return false;
        }
        String key = rawKey.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
        return loadPlayer(uuid).contains(key);
    }

    public boolean hasAnyDiscovered(UUID uuid, Collection<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return true;
        }
        Set<String> set = loadPlayer(uuid);
        for (String k : keys) {
            if (set.contains(k.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public int countDiscovered(UUID uuid) {
        return loadPlayer(uuid).size();
    }

    public void scanInventory(Player player) {
        UUID uuid = player.getUniqueId();
        for (ItemStack it : player.getInventory().getContents()) {
            if (it != null && !it.getType().isAir()) {
                markDiscovered(uuid, it.getType());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        loadPlayer(event.getPlayer().getUniqueId());
        scanInventory(event.getPlayer());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        unloadPlayer(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();
        markDiscovered(uuid, event.getBlock().getType());
        ItemStack tool = p.getInventory().getItemInMainHand();
        for (ItemStack drop : event.getBlock().getDrops(tool, p)) {
            if (drop != null && !drop.getType().isAir()) {
                markDiscovered(uuid, drop.getType());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p) {
            markDiscovered(p.getUniqueId(), event.getItem().getItemStack().getType());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player p) {
            ItemStack result = event.getRecipe().getResult();
            if (result != null && !result.getType().isAir()) {
                markDiscovered(p.getUniqueId(), result.getType());
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() instanceof Item item) {
            markDiscovered(event.getPlayer().getUniqueId(), item.getItemStack().getType());
        }
    }
}
