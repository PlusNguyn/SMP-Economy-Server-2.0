package vn.smp.sqlite;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockDropItemEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.inventory.PrepareSmithingEvent;
import org.bukkit.event.player.PlayerFishEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.SmithingInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.Collection;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class DiscoveryListener implements Listener {
    public static final NamespacedKey FROM_BIAN_KEY = new NamespacedKey("survival_events", "from_bian");
    private static final String BIAN_BLOCKS_NS = "bian_blocks";

    private final SqliteStore store;
    private final ConcurrentHashMap<UUID, Set<String>> cache = new ConcurrentHashMap<>();
    private final Set<String> bianBlocks = ConcurrentHashMap.newKeySet();
    private final ConcurrentHashMap<String, Long> recentBrokenBianBlocks = new ConcurrentHashMap<>();

    public DiscoveryListener(SqliteStore store) {
        this.store = store;
        for (String k : store.keys(BIAN_BLOCKS_NS)) {
            bianBlocks.add(k);
        }
    }

    public static boolean isFromBian(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) {
            return false;
        }
        ItemMeta meta = item.getItemMeta();
        return meta != null && meta.getPersistentDataContainer().has(FROM_BIAN_KEY);
    }

    public static void tagFromBian(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            return;
        }
        ItemMeta meta = item.getItemMeta();
        if (meta == null) {
            return;
        }
        meta.getPersistentDataContainer().set(FROM_BIAN_KEY, PersistentDataType.STRING, "1");
        item.setItemMeta(meta);
    }

    private static String blockKey(Block block) {
        return block.getWorld().getName() + ":" + block.getX() + ":" + block.getY() + ":" + block.getZ();
    }

    private void markRecentBrokenBian(String key) {
        long now = System.currentTimeMillis();
        recentBrokenBianBlocks.entrySet().removeIf(e -> now - e.getValue() > 2000L);
        recentBrokenBianBlocks.put(key, now);
    }

    private boolean consumeRecentBrokenBian(String key) {
        Long ts = recentBrokenBianBlocks.remove(key);
        return ts != null && (System.currentTimeMillis() - ts) <= 2000L;
    }

    private static boolean hasBianIngredient(ItemStack[] matrix) {
        if (matrix == null) {
            return false;
        }
        for (ItemStack it : matrix) {
            if (isFromBian(it)) {
                return true;
            }
        }
        return false;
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
            if (it != null && !it.getType().isAir() && !isFromBian(it)) {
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
    public void onPlace(BlockPlaceEvent event) {
        String key = blockKey(event.getBlockPlaced());
        if (isFromBian(event.getItemInHand())) {
            if (bianBlocks.add(key)) {
                store.set(BIAN_BLOCKS_NS, key, "1");
            }
        } else if (bianBlocks.remove(key)) {
            store.delete(BIAN_BLOCKS_NS, key);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        String key = blockKey(block);
        if (bianBlocks.remove(key)) {
            store.delete(BIAN_BLOCKS_NS, key);
            markRecentBrokenBian(key);
            return;
        }
        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();
        markDiscovered(uuid, block.getType());
        ItemStack tool = p.getInventory().getItemInMainHand();
        for (ItemStack drop : block.getDrops(tool, p)) {
            if (drop != null && !drop.getType().isAir()) {
                markDiscovered(uuid, drop.getType());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBlockDropItem(BlockDropItemEvent event) {
        if (!consumeRecentBrokenBian(blockKey(event.getBlock()))) {
            return;
        }
        for (Item drop : event.getItems()) {
            ItemStack st = drop.getItemStack();
            tagFromBian(st);
            drop.setItemStack(st);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p) {
            ItemStack st = event.getItem().getItemStack();
            if (isFromBian(st)) {
                return;
            }
            markDiscovered(p.getUniqueId(), st.getType());
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (!hasBianIngredient(event.getInventory().getMatrix())) {
            return;
        }
        ItemStack result = event.getInventory().getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack tagged = result.clone();
        tagFromBian(tagged);
        event.getInventory().setResult(tagged);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCraft(CraftItemEvent event) {
        if (event.getWhoClicked() instanceof Player p) {
            if (hasBianIngredient(event.getInventory().getMatrix())) {
                return;
            }
            ItemStack result = event.getRecipe().getResult();
            if (result != null && !result.getType().isAir() && !isFromBian(result)) {
                markDiscovered(p.getUniqueId(), result.getType());
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPrepareSmithing(PrepareSmithingEvent event) {
        SmithingInventory inv = event.getInventory();
        if (!isFromBian(inv.getInputEquipment())
                && !isFromBian(inv.getInputMineral())
                && !isFromBian(inv.getInputTemplate())) {
            return;
        }
        ItemStack result = event.getResult();
        if (result == null || result.getType().isAir()) {
            return;
        }
        ItemStack tagged = result.clone();
        tagFromBian(tagged);
        event.setResult(tagged);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFish(PlayerFishEvent event) {
        if (event.getState() == PlayerFishEvent.State.CAUGHT_FISH && event.getCaught() instanceof Item item) {
            markDiscovered(event.getPlayer().getUniqueId(), item.getItemStack().getType());
        }
    }
}
