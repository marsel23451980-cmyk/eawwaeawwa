package me.pafias.pffa.services;

import me.pafias.pffa.objects.Spawn;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;

/**
 * Handles spawn_menu.yml: the layout and look of the "Spawn selector" GUI
 * (title, size, slots, items, names, lore, colors, filler, update interval).
 */
public class SpawnMenuConfig {

    /** Per-spawn overrides. Every field except slot may be null (= use the defaults). */
    public static class Entry {
        public int slot = -1;
        public Material material;
        public String name;
        public List<String> lore;
        public Boolean glow;
        public Integer customModelData;
        public Integer amount;
    }

    private final pFFA plugin;
    private final File file;

    private String title;
    private int rows;
    private int updateTicks;
    private boolean countVisibleOnly;
    private boolean hideFlags;

    private boolean fillerEnabled;
    private Material fillerMaterial;
    private String fillerName;

    private String defaultName;
    private List<String> defaultLore;
    private boolean defaultGlow;
    private List<String> lockedLore;

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public SpawnMenuConfig(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "spawn_menu.yml");
        reload();
    }

    public void reload() {
        if (!file.exists())
            plugin.saveResource("spawn_menu.yml", false);
        final YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);

        title = yml.getString("title", "&8Spawn selector");
        rows = Math.max(1, Math.min(6, yml.getInt("rows", 3)));
        updateTicks = Math.max(10, yml.getInt("update_interval_ticks", 40));
        countVisibleOnly = yml.getBoolean("count_visible_players_only", true);
        hideFlags = yml.getBoolean("hide_item_flags", true);

        fillerEnabled = yml.getBoolean("filler.enabled", false);
        fillerMaterial = parseMaterial(yml.getString("filler.material"), Material.GRAY_STAINED_GLASS_PANE);
        fillerName = yml.getString("filler.name", " ");

        defaultName = yml.getString("default_item.name", "&b&l{name}");
        defaultLore = yml.getStringList("default_item.lore");
        defaultGlow = yml.getBoolean("default_item.glow", false);
        lockedLore = yml.getStringList("locked_lore");

        entries.clear();
        final ConfigurationSection spawns = yml.getConfigurationSection("spawns");
        if (spawns != null) {
            for (final String key : spawns.getKeys(false)) {
                final ConfigurationSection s = spawns.getConfigurationSection(key);
                if (s == null) continue;
                final Entry e = new Entry();
                e.slot = s.getInt("slot", -1);
                if (s.isString("material")) {
                    e.material = parseMaterial(s.getString("material"), null);
                    if (e.material == null)
                        plugin.getLogger().warning("spawn_menu.yml: invalid material for spawn '" + key + "': " + s.getString("material"));
                }
                if (s.isString("name")) e.name = s.getString("name");
                if (s.isList("lore")) e.lore = s.getStringList("lore");
                if (s.isBoolean("glow")) e.glow = s.getBoolean("glow");
                if (s.isInt("custom_model_data")) e.customModelData = s.getInt("custom_model_data");
                if (s.isInt("amount")) e.amount = Math.max(1, Math.min(64, s.getInt("amount")));
                entries.put(key.toLowerCase(), e);
            }
        }
    }

    private static Material parseMaterial(@Nullable String name, @Nullable Material def) {
        if (name == null) return def;
        final Material m = Material.matchMaterial(name.trim());
        return m == null ? def : m;
    }

    // ---- getters ----

    public String getTitle() {
        return title;
    }

    public int getRows() {
        return rows;
    }

    public int getSize() {
        return rows * 9;
    }

    public int getUpdateTicks() {
        return updateTicks;
    }

    public boolean isCountVisibleOnly() {
        return countVisibleOnly;
    }

    public boolean isFillerEnabled() {
        return fillerEnabled;
    }

    @Nullable
    public Entry getEntry(String spawnName) {
        return entries.get(spawnName.toLowerCase());
    }

    // ---- layout ----

    /**
     * Decides which slot every spawn goes into. Spawns with a valid, unique slot in the config
     * keep it; the rest are put in the first free slots (in the order they were loaded).
     * Spawns that don't fit are skipped.
     */
    public LinkedHashMap<Integer, Spawn> layout(Collection<Spawn> spawns) {
        final int size = getSize();
        final LinkedHashMap<Integer, Spawn> result = new LinkedHashMap<>();
        final List<Spawn> unplaced = new ArrayList<>();
        for (final Spawn spawn : spawns) {
            final Entry e = getEntry(spawn.getName());
            if (e != null && e.slot >= 0 && e.slot < size && !result.containsKey(e.slot))
                result.put(e.slot, spawn);
            else
                unplaced.add(spawn);
        }
        int slot = 0;
        for (final Spawn spawn : unplaced) {
            while (slot < size && result.containsKey(slot)) slot++;
            if (slot >= size) {
                plugin.getLogger().warning("spawn_menu.yml: no free slot left for spawn '" + spawn.getName() + "'. Increase 'rows' or change slots.");
                break;
            }
            result.put(slot, spawn);
        }
        return result;
    }

    public ItemStack fillerItem() {
        final ItemStack item = new ItemStack(fillerMaterial);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.displayName(CC.a(fillerName));
            if (hideFlags) meta.addItemFlags(ItemFlag.values());
            item.setItemMeta(meta);
        }
        return item;
    }

    /**
     * Builds the GUI item of a spawn.
     * Placeholders: {name}, {players} (alias {nearby}), {permission}
     */
    public ItemStack buildItem(Spawn spawn, int players, boolean locked) {
        final Entry e = getEntry(spawn.getName());

        final ItemStack base = spawn.getGuiItem();
        Material material = e != null && e.material != null ? e.material : (base != null ? base.getType() : Material.GRASS_BLOCK);
        final ItemStack item = new ItemStack(material, e != null && e.amount != null ? e.amount : 1);
        final ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        final String rawName = e != null && e.name != null ? e.name : defaultName;
        meta.displayName(CC.a(replace(rawName, spawn, players)));

        final List<String> rawLore = new ArrayList<>(e != null && e.lore != null ? e.lore : defaultLore);
        if (locked) rawLore.addAll(lockedLore);
        final List<net.kyori.adventure.text.Component> lore = new ArrayList<>(rawLore.size());
        for (final String line : rawLore)
            lore.add(CC.a(replace(line, spawn, players)));
        meta.lore(lore);

        final boolean glow = e != null && e.glow != null ? e.glow : defaultGlow;
        if (glow) meta.setEnchantmentGlintOverride(true);
        if (e != null && e.customModelData != null) meta.setCustomModelData(e.customModelData);
        if (hideFlags) meta.addItemFlags(ItemFlag.values());

        item.setItemMeta(meta);
        return item;
    }

    private String replace(String text, Spawn spawn, int players) {
        return text
                .replace("{name}", spawn.getName())
                .replace("{players}", String.valueOf(players))
                .replace("{nearby}", String.valueOf(players))
                .replace("{permission}", spawn.hasPermission() ? spawn.getPermission() : "");
    }

    // ---- editing (used by /ffa savespawn, /ffa deletespawn) ----

    /** Adds a spawn to spawn_menu.yml (first free slot) if it isn't listed yet. */
    public void addEntry(String spawnName, Material material) {
        if (entries.containsKey(spawnName.toLowerCase())) return;
        final Set<Integer> used = new HashSet<>();
        for (final Entry e : entries.values())
            if (e.slot >= 0) used.add(e.slot);
        int slot = 0;
        while (used.contains(slot)) slot++;

        final YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        final String path = "spawns." + spawnName;
        yml.set(path + ".slot", slot);
        yml.set(path + ".material", material.name());
        save(yml);
        reload();
    }

    public boolean removeEntry(String spawnName) {
        final YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        final ConfigurationSection spawns = yml.getConfigurationSection("spawns");
        if (spawns == null) return false;
        boolean removed = false;
        for (final String key : spawns.getKeys(false)) {
            if (key.equalsIgnoreCase(spawnName)) {
                yml.set("spawns." + key, null);
                removed = true;
            }
        }
        if (removed) {
            save(yml);
            reload();
        }
        return removed;
    }

    /** Moves a spawn to another slot (used by /ffa spawnslot). Returns false if the slot is invalid. */
    public boolean setSlot(String spawnName, int slot) {
        if (slot < 0 || slot >= getSize()) return false;
        final YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        // Free the slot if another spawn uses it
        final ConfigurationSection spawns = yml.getConfigurationSection("spawns");
        if (spawns != null) {
            for (final String key : spawns.getKeys(false)) {
                if (!key.equalsIgnoreCase(spawnName) && spawns.getInt(key + ".slot", -1) == slot)
                    spawns.set(key + ".slot", -1);
            }
        }
        yml.set("spawns." + spawnName + ".slot", slot);
        save(yml);
        reload();
        return true;
    }

    private void save(YamlConfiguration yml) {
        try {
            yml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save spawn_menu.yml: " + ex.getMessage());
        }
    }

}
