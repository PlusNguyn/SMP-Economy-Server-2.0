package vn.smp.sqlite;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

public final class ShopUnlockManager {
    public static final class UnlockRule {
        public final String id;
        public final String displayName;
        public final int requiredLevel;
        public final List<String> requiredKeys;
        public final List<String> prefixes;
        public final List<String> exactMaterials;
        public final boolean requireDiscovered;

        public UnlockRule(String id, String displayName, int requiredLevel, List<String> requiredKeys,
                          List<String> prefixes, List<String> exactMaterials, boolean requireDiscovered) {
            this.id = id;
            this.displayName = displayName;
            this.requiredLevel = Math.max(1, requiredLevel);
            this.requiredKeys = Collections.unmodifiableList(requiredKeys);
            this.prefixes = Collections.unmodifiableList(prefixes);
            this.exactMaterials = Collections.unmodifiableList(exactMaterials);
            this.requireDiscovered = requireDiscovered;
        }
    }

    public static final class ResolvedRequirement {
        public final String setId;
        public final String displayName;
        public final int requiredLevel;
        public final List<String> requiredKeys;
        public final boolean requireDiscovered;
        public final String exactMaterialKey;

        public ResolvedRequirement(String setId, String displayName, int requiredLevel,
                                   List<String> requiredKeys, boolean requireDiscovered, String exactMaterialKey) {
            this.setId = setId;
            this.displayName = displayName;
            this.requiredLevel = requiredLevel;
            this.requiredKeys = requiredKeys;
            this.requireDiscovered = requireDiscovered;
            this.exactMaterialKey = exactMaterialKey;
        }

        public String primaryKeyLabel() {
            if (requiredKeys.isEmpty()) {
                return exactMaterialKey;
            }
            return requiredKeys.get(0);
        }
    }

    private final File configFile;
    private final Logger logger;
    private final List<UnlockRule> rules = new ArrayList<>();
    private final Map<String, UnlockRule> ruleById = new LinkedHashMap<>();
    private final Map<String, UnlockRule> exactMap = new LinkedHashMap<>();

    private boolean enabled = true;
    private boolean adminBypass = false;
    private int defaultLevel = 1;
    private boolean defaultRequireDiscovered = true;
    private double buyXpRate = 0.03;
    private double sellXpRate = 0.05;
    private double maxXpPerTransaction = 5000.0;

    public ShopUnlockManager(File dataFolder, Logger logger) {
        this.configFile = new File(dataFolder, "shop_unlocks.yml");
        this.logger = logger;
    }

    public synchronized void load() {
        if (!configFile.exists()) {
            writeDefaultConfig();
        }
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(configFile);
        enabled = cfg.getBoolean("enabled", true);
        adminBypass = cfg.getBoolean("admin-bypass", false);
        defaultLevel = Math.max(1, cfg.getInt("default-level", 1));
        defaultRequireDiscovered = cfg.getBoolean("default-require-discovered", true);
        buyXpRate = Math.max(0.0, cfg.getDouble("xp.buy-rate", 0.03));
        sellXpRate = Math.max(0.0, cfg.getDouble("xp.sell-rate", 0.05));
        maxXpPerTransaction = Math.max(1.0, cfg.getDouble("xp.max-per-transaction", 5000.0));

        rules.clear();
        ruleById.clear();
        exactMap.clear();

        ConfigurationSection sets = cfg.getConfigurationSection("sets");
        if (sets != null) {
            for (String id : sets.getKeys(false)) {
                ConfigurationSection s = sets.getConfigurationSection(id);
                if (s == null) {
                    continue;
                }
                String name = s.getString("name", id);
                int level = Math.max(1, s.getInt("level", 1));
                boolean reqDisc = s.getBoolean("require-discovered", true);

                List<String> reqKeys = normalizeList(s.getStringList("require-keys"));
                if (reqKeys.isEmpty()) {
                    String single = s.getString("require-key", "");
                    if (!single.isEmpty()) {
                        reqKeys = Collections.singletonList(single.toLowerCase(Locale.ROOT));
                    }
                }
                List<String> prefixes = normalizeList(s.getStringList("prefixes"));
                List<String> exacts = normalizeList(s.getStringList("materials"));

                UnlockRule rule = new UnlockRule(id, name, level, reqKeys, prefixes, exacts, reqDisc);
                rules.add(rule);
                ruleById.put(id.toLowerCase(Locale.ROOT), rule);
                for (String mat : exacts) {
                    exactMap.put(mat, rule);
                }
            }
        }
        logger.info("Loaded " + rules.size() + " EconomyShopGUI unlock sets from " + configFile.getName());
    }

    private List<String> normalizeList(List<String> raw) {
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String s : raw) {
            if (s != null) {
                String n = s.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
                if (!n.isEmpty()) {
                    out.add(n);
                }
            }
        }
        return out;
    }

    public synchronized ResolvedRequirement resolve(Material mat) {
        if (mat == null) {
            return new ResolvedRequirement("default", "Vật phẩm", defaultLevel, Collections.emptyList(), defaultRequireDiscovered, "air");
        }
        return resolveByKey(mat.name().toLowerCase(Locale.ROOT));
    }

    public synchronized ResolvedRequirement resolveByKey(String rawKey) {
        String key = rawKey == null ? "" : rawKey.trim().toLowerCase(Locale.ROOT).replace("minecraft:", "").replace(' ', '_');
        UnlockRule exact = exactMap.get(key);
        if (exact != null) {
            return toResolved(exact, key);
        }
        for (UnlockRule rule : rules) {
            for (String prefix : rule.prefixes) {
                if (key.startsWith(prefix)) {
                    return toResolved(rule, key);
                }
            }
        }
        int fallbackLv = inferFallbackLevel(key);
        return new ResolvedRequirement(
                "item_" + key,
                prettify(key),
                fallbackLv,
                Collections.singletonList(key),
                defaultRequireDiscovered,
                key
        );
    }

    private ResolvedRequirement toResolved(UnlockRule rule, String matKey) {
        List<String> keys = new ArrayList<>(rule.requiredKeys);
        if (!keys.contains(matKey)) {
            keys.add(matKey);
        }
        return new ResolvedRequirement(rule.id, rule.displayName, rule.requiredLevel, keys, rule.requireDiscovered, matKey);
    }

    private int inferFallbackLevel(String key) {
        if (key.contains("spawner") || key.contains("nether_star") || key.equals("beacon") || key.equals("elytra") || key.equals("mace") || key.equals("heavy_core")) {
            return 120;
        }
        if (key.contains("netherite")) {
            return 90;
        }
        if (key.contains("shulker") || key.contains("end_") || key.contains("purpur") || key.equals("chorus_fruit") || key.equals("dragon_breath")) {
            return 75;
        }
        if (key.contains("diamond") || key.contains("totem") || key.contains("trident")) {
            return 55;
        }
        if (key.contains("emerald") || key.contains("enchanted") || key.contains("blaze") || key.contains("ghast") || key.contains("soul_")) {
            return 40;
        }
        if (key.contains("gold") || key.contains("lapis") || key.contains("redstone") || key.contains("quartz") || key.contains("prismarine")) {
            return 30;
        }
        if (key.contains("iron") || key.contains("copper") || key.contains("obsidian")) {
            return 20;
        }
        if (key.contains("spawn_egg")) {
            return 100;
        }
        return defaultLevel;
    }

    private String prettify(String key) {
        String[] parts = key.split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return sb.toString();
    }

    public synchronized boolean isEnabled() {
        return enabled;
    }

    public synchronized boolean isAdminBypass() {
        return adminBypass;
    }

    public synchronized double getBuyXpRate() {
        return buyXpRate;
    }

    public synchronized double getSellXpRate() {
        return sellXpRate;
    }

    public synchronized double getMaxXpPerTransaction() {
        return maxXpPerTransaction;
    }

    public synchronized List<UnlockRule> getRules() {
        return new ArrayList<>(rules);
    }

    public synchronized UnlockRule getRule(String id) {
        if (id == null) {
            return null;
        }
        return ruleById.get(id.toLowerCase(Locale.ROOT));
    }

    private void writeDefaultConfig() {
        File parent = configFile.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("enabled", true);
        cfg.set("admin-bypass", false);
        cfg.set("default-level", 1);
        cfg.set("default-require-discovered", true);
        cfg.set("xp.buy-rate", 0.03);
        cfg.set("xp.sell-rate", 0.05);
        cfg.set("xp.max-per-transaction", 5000.0);

        addSet(cfg, "oak_wood", "Bộ Gỗ Sồi", 1, List.of("oak_log", "oak_wood"), List.of("oak_"), List.of("stripped_oak_log", "stripped_oak_wood"));
        addSet(cfg, "spruce_wood", "Bộ Gỗ Vân Sam", 3, List.of("spruce_log", "spruce_wood"), List.of("spruce_"), List.of("stripped_spruce_log", "stripped_spruce_wood"));
        addSet(cfg, "birch_wood", "Bộ Gỗ Bạch Dương", 6, List.of("birch_log", "birch_wood"), List.of("birch_"), List.of("stripped_birch_log", "stripped_birch_wood"));
        addSet(cfg, "jungle_wood", "Bộ Gỗ Rừng", 9, List.of("jungle_log", "jungle_wood"), List.of("jungle_"), List.of("stripped_jungle_log", "stripped_jungle_wood"));
        addSet(cfg, "acacia_wood", "Bộ Gỗ Keo", 12, List.of("acacia_log", "acacia_wood"), List.of("acacia_"), List.of("stripped_acacia_log", "stripped_acacia_wood"));
        addSet(cfg, "cherry_wood", "Bộ Trang Trí Gỗ Anh Đào", 15, List.of("cherry_log", "cherry_wood"), List.of("cherry_"), List.of("stripped_cherry_log", "stripped_cherry_wood"));
        addSet(cfg, "dark_oak_wood", "Bộ Gỗ Sồi Sẫm", 18, List.of("dark_oak_log", "dark_oak_wood"), List.of("dark_oak_"), List.of("stripped_dark_oak_log", "stripped_dark_oak_wood"));
        addSet(cfg, "mangrove_wood", "Bộ Gỗ Đước", 22, List.of("mangrove_log", "mangrove_wood"), List.of("mangrove_"), List.of("stripped_mangrove_log", "stripped_mangrove_wood"));
        addSet(cfg, "bamboo_set", "Bộ Tre", 25, List.of("bamboo", "bamboo_block"), List.of("bamboo_"), List.of());
        addSet(cfg, "pale_oak_wood", "Bộ Gỗ Sồi Nhạt", 28, List.of("pale_oak_log", "pale_oak_wood"), List.of("pale_oak_"), List.of("stripped_pale_oak_log", "stripped_pale_oak_wood"));

        addSet(cfg, "stone_basic", "Bộ Đá Cơ Bản", 2, List.of("cobblestone", "stone"), List.of("cobblestone", "stone_"), List.of("stone", "smooth_stone", "mossy_cobblestone", "mossy_stone_bricks"));
        addSet(cfg, "granite_diorite_andesite", "Bộ Đá Hoa Cương / Diorite / Andesite", 5, List.of("granite", "diorite", "andesite"), List.of("granite", "polished_granite", "diorite", "polished_diorite", "andesite", "polished_andesite"), List.of());
        addSet(cfg, "deepslate_set", "Bộ Đá Sâu (Deepslate)", 10, List.of("cobbled_deepslate", "deepslate"), List.of("deepslate", "cobbled_deepslate", "polished_deepslate", "chiseled_deepslate", "cracked_deepslate"), List.of());
        addSet(cfg, "sandstone_set", "Bộ Đá Cát (Sandstone)", 11, List.of("sand", "sandstone"), List.of("sandstone", "red_sandstone", "smooth_sandstone", "cut_sandstone", "chiseled_sandstone"), List.of("sand", "red_sand"));
        addSet(cfg, "tuff_set", "Bộ Đá Tuff", 14, List.of("tuff"), List.of("tuff", "polished_tuff", "chiseled_tuff"), List.of());
        addSet(cfg, "brick_set", "Bộ Gạch Nung", 16, List.of("clay_ball", "brick"), List.of("brick"), List.of("clay", "clay_ball", "mud_bricks"));
        addSet(cfg, "farming_basic", "Bộ Nông Sản Cơ Bản", 4, List.of("wheat", "wheat_seeds", "carrot", "potato"), List.of(), List.of("wheat", "wheat_seeds", "hay_block", "bread", "carrot", "potato", "baked_potato", "beetroot", "beetroot_seeds"));
        addSet(cfg, "copper_set", "Bộ Đồng", 18, List.of("raw_copper", "copper_ingot"), List.of("copper_", "exposed_copper", "weathered_copper", "oxidized_copper", "waxed_"), List.of("raw_copper", "copper_ingot"));
        addSet(cfg, "iron_set", "Bộ Sắt", 22, List.of("raw_iron", "iron_ingot"), List.of("iron_"), List.of("raw_iron", "raw_iron_block", "iron_ingot", "iron_block"));
        addSet(cfg, "glass_set", "Bộ Thủy Tinh", 24, List.of("sand", "glass"), List.of(), List.of("glass", "glass_pane", "tinted_glass"));
        addSet(cfg, "wool_set", "Bộ Len & Thảm", 20, List.of("white_wool", "string"), List.of(), List.of("white_wool", "orange_wool", "magenta_wool", "light_blue_wool", "yellow_wool", "lime_wool", "pink_wool", "gray_wool", "light_gray_wool", "cyan_wool", "purple_wool", "blue_wool", "brown_wool", "green_wool", "red_wool", "black_wool"));
        addSet(cfg, "gold_set", "Bộ Vàng", 30, List.of("raw_gold", "gold_ingot"), List.of("gold_", "golden_"), List.of("raw_gold", "raw_gold_block", "gold_ingot", "gold_block"));
        addSet(cfg, "redstone_lapis", "Bộ Redstone & Lapis", 32, List.of("redstone", "lapis_lazuli"), List.of("redstone", "lapis_"), List.of("repeater", "comparator", "observer", "piston", "sticky_piston", "hopper", "dropper", "dispenser"));
        addSet(cfg, "quartz_set", "Bộ Thạch Anh Nether", 40, List.of("quartz"), List.of("quartz", "smooth_quartz", "chiseled_quartz"), List.of("quartz_block", "nether_quartz_ore"));
        addSet(cfg, "crimson_wood", "Bộ Gỗ Đỏ Nether (Crimson)", 45, List.of("crimson_stem", "crimson_hyphae"), List.of("crimson_"), List.of("stripped_crimson_stem", "stripped_crimson_hyphae"));
        addSet(cfg, "warped_wood", "Bộ Gỗ Xanh Nether (Warped)", 50, List.of("warped_stem", "warped_hyphae"), List.of("warped_"), List.of("stripped_warped_stem", "stripped_warped_hyphae"));
        addSet(cfg, "blackstone_basalt", "Bộ Đá Đen & Basalt", 48, List.of("blackstone", "basalt"), List.of("blackstone", "polished_blackstone", "chiseled_polished_blackstone", "basalt", "polished_basalt", "smooth_basalt"), List.of());
        addSet(cfg, "prismarine_set", "Bộ Hải Thạch (Prismarine)", 52, List.of("prismarine_shard", "prismarine"), List.of("prismarine"), List.of("sea_lantern", "dark_prismarine"));
        addSet(cfg, "diamond_set", "Bộ Kim Cương", 55, List.of("diamond"), List.of("diamond_"), List.of("diamond", "diamond_block"));
        addSet(cfg, "obsidian_set", "Bộ Hắc Diện Thạch", 60, List.of("obsidian"), List.of(), List.of("obsidian", "crying_obsidian", "ender_chest"));
        addSet(cfg, "end_set", "Bộ The End & Purpur", 75, List.of("end_stone", "purpur_block", "shulker_shell"), List.of("end_stone", "purpur_", "shulker_"), List.of("ender_pearl", "ender_eye", "end_rod", "chorus_fruit"));
        addSet(cfg, "netherite_set", "Bộ Netherite", 90, List.of("ancient_debris", "netherite_ingot", "netherite_scrap"), List.of("netherite_"), List.of("ancient_debris", "netherite_scrap", "netherite_ingot", "netherite_block"));
        addSet(cfg, "legendary_items", "Vật Phẩm Huyền Thoại", 120, List.of("nether_star", "elytra", "beacon"), List.of(), List.of("nether_star", "beacon", "elytra", "mace", "heavy_core", "totem_of_undying", "enchanted_golden_apple"));

        try {
            cfg.save(configFile);
        } catch (IOException e) {
            logger.warning("Failed to write default shop_unlocks.yml: " + e.getMessage());
        }
    }

    private void addSet(YamlConfiguration cfg, String id, String name, int level,
                        List<String> reqKeys, List<String> prefixes, List<String> materials) {
        String base = "sets." + id + ".";
        cfg.set(base + "name", name);
        cfg.set(base + "level", level);
        cfg.set(base + "require-discovered", true);
        cfg.set(base + "require-keys", reqKeys);
        if (!prefixes.isEmpty()) {
            cfg.set(base + "prefixes", prefixes);
        }
        if (!materials.isEmpty()) {
            cfg.set(base + "materials", materials);
        }
    }
}
