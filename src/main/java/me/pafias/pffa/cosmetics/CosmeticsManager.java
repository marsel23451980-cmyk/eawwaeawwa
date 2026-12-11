package me.pafias.pffa.cosmetics;

import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ArmorMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.trim.ArmorTrim;
import org.bukkit.inventory.meta.trim.TrimMaterial;
import org.bukkit.inventory.meta.trim.TrimPattern;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cosmetics: armor trims (/trims) and chat tags / titles (/tags).
 * <ul>
 *     <li>Trims: every trim pattern x every trim material that the server's registry knows.</li>
 *     <li>Tags: created by admins in game, equipped by players. Stored in {@code tags.yml}.</li>
 * </ul>
 * Player selections are stored in {@code cosmetics.yml}.
 */
public class CosmeticsManager implements Listener {

    public record Tag(String id, String display, String permission, String description) {
        public boolean hasPermission() {
            return permission != null && !permission.isBlank();
        }
    }

    private static final class PlayerCosmetics {
        String trimPattern;
        String trimMaterial;
        String tag;
        final Set<String> ownedTags = ConcurrentHashMap.newKeySet();
        final Set<String> ownedTrims = ConcurrentHashMap.newKeySet(); // pattern keys, e.g. minecraft:coast
    }

    private enum MenuType {TRIM_PATTERN, TRIM_MATERIAL, TAGS}

    private static final class MenuHolder implements InventoryHolder {
        final MenuType type;
        final String pattern; // only for TRIM_MATERIAL
        final Map<Integer, String> slots = new HashMap<>();
        Inventory inventory;

        MenuHolder(MenuType type, @Nullable String pattern) {
            this.type = type;
            this.pattern = pattern;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final String REMOVE = "__remove__";
    private static final String BACK = "__back__";

    private final pFFA plugin;
    private final File tagsFile;
    private final File playersFile;
    private final Map<String, Tag> tags = new LinkedHashMap<>();
    private final Map<UUID, PlayerCosmetics> players = new ConcurrentHashMap<>();

    public CosmeticsManager(pFFA plugin) {
        this.plugin = plugin;
        this.tagsFile = new File(plugin.getDataFolder(), "tags.yml");
        this.playersFile = new File(plugin.getDataFolder(), "cosmetics.yml");
        load();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ helpers

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public static String prettify(String key) {
        final StringBuilder builder = new StringBuilder();
        for (String part : key.split("[_\\-]")) {
            if (part.isEmpty()) continue;
            if (builder.length() > 0) builder.append(' ');
            builder.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return builder.toString();
    }

    private PlayerCosmetics data(UUID uuid) {
        return players.computeIfAbsent(uuid, ignored -> new PlayerCosmetics());
    }

    /** Online player, or one who has joined before; null if unknown. */
    @Nullable
    public static OfflinePlayer findPlayer(String name) {
        final Player online = Bukkit.getPlayerExact(name);
        return online != null ? online : Bukkit.getOfflinePlayerIfCached(name);
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        tags.clear();
        players.clear();
        if (tagsFile.exists()) {
            final YamlConfiguration config = YamlConfiguration.loadConfiguration(tagsFile);
            final ConfigurationSection section = config.getConfigurationSection("tags");
            if (section != null) {
                for (String id : section.getKeys(false)) {
                    final ConfigurationSection tag = section.getConfigurationSection(id);
                    if (tag == null) continue;
                    tags.put(id.toLowerCase(Locale.ROOT), new Tag(
                            id.toLowerCase(Locale.ROOT),
                            tag.getString("display", id),
                            tag.getString("permission", ""),
                            tag.getString("description", "")));
                }
            }
        }
        if (playersFile.exists()) {
            final YamlConfiguration config = YamlConfiguration.loadConfiguration(playersFile);
            final ConfigurationSection section = config.getConfigurationSection("players");
            if (section != null) {
                for (String key : section.getKeys(false)) {
                    final UUID uuid;
                    try {
                        uuid = UUID.fromString(key);
                    } catch (IllegalArgumentException ex) {
                        continue;
                    }
                    final ConfigurationSection s = section.getConfigurationSection(key);
                    if (s == null) continue;
                    final PlayerCosmetics pc = new PlayerCosmetics();
                    pc.trimPattern = s.getString("trim_pattern");
                    pc.trimMaterial = s.getString("trim_material");
                    pc.tag = s.getString("tag");
                    pc.ownedTags.addAll(s.getStringList("owned_tags"));
                    pc.ownedTrims.addAll(s.getStringList("owned_trims"));
                    players.put(uuid, pc);
                }
            }
        }
    }

    private synchronized void saveTags() {
        final YamlConfiguration config = new YamlConfiguration();
        for (Tag tag : tags.values()) {
            final String path = "tags." + tag.id();
            config.set(path + ".display", tag.display());
            config.set(path + ".permission", tag.permission() == null ? "" : tag.permission());
            config.set(path + ".description", tag.description() == null ? "" : tag.description());
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(tagsFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save tags.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    private synchronized void savePlayers() {
        final YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerCosmetics> entry : players.entrySet()) {
            final PlayerCosmetics pc = entry.getValue();
            if (pc.trimPattern == null && pc.tag == null && pc.ownedTags.isEmpty() && pc.ownedTrims.isEmpty()) continue;
            final String path = "players." + entry.getKey();
            config.set(path + ".trim_pattern", pc.trimPattern);
            config.set(path + ".trim_material", pc.trimMaterial);
            config.set(path + ".tag", pc.tag);
            config.set(path + ".owned_tags", new ArrayList<>(pc.ownedTags));
            config.set(path + ".owned_trims", new ArrayList<>(pc.ownedTrims));
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(playersFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save cosmetics.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void shutdown() {
        saveTags();
        savePlayers();
    }

    // ------------------------------------------------------------------ trims

    @Nullable
    private static TrimPattern lookupPattern(@Nullable String key) {
        if (key == null) return null;
        final NamespacedKey namespacedKey = NamespacedKey.fromString(key);
        return namespacedKey == null ? null : Registry.TRIM_PATTERN.get(namespacedKey);
    }

    @Nullable
    private static TrimMaterial lookupMaterial(@Nullable String key) {
        if (key == null) return null;
        final NamespacedKey namespacedKey = NamespacedKey.fromString(key);
        return namespacedKey == null ? null : Registry.TRIM_MATERIAL.get(namespacedKey);
    }

    private static String keyOf(TrimPattern pattern) {
        final NamespacedKey key = Registry.TRIM_PATTERN.getKey(pattern);
        return key == null ? "unknown" : key.toString();
    }

    private static String keyOf(TrimMaterial material) {
        final NamespacedKey key = Registry.TRIM_MATERIAL.getKey(material);
        return key == null ? "unknown" : key.toString();
    }

    private static String pathOf(String namespacedKey) {
        final int colon = namespacedKey.indexOf(':');
        return colon >= 0 ? namespacedKey.substring(colon + 1) : namespacedKey;
    }

    public static Material patternIcon(String key) {
        final Material material = Material.matchMaterial(pathOf(key).toUpperCase(Locale.ROOT) + "_ARMOR_TRIM_SMITHING_TEMPLATE");
        return material != null ? material : Material.PAPER;
    }

    private static Material materialIcon(String key) {
        final String icon = switch (pathOf(key)) {
            case "amethyst" -> "AMETHYST_SHARD";
            case "copper" -> "COPPER_INGOT";
            case "diamond" -> "DIAMOND";
            case "emerald" -> "EMERALD";
            case "gold" -> "GOLD_INGOT";
            case "iron" -> "IRON_INGOT";
            case "lapis" -> "LAPIS_LAZULI";
            case "netherite" -> "NETHERITE_INGOT";
            case "quartz" -> "QUARTZ";
            case "redstone" -> "REDSTONE";
            case "resin" -> "RESIN_CLUMP";
            default -> "NETHER_STAR";
        };
        final Material material = Material.matchMaterial(icon);
        return material != null ? material : Material.NETHER_STAR;
    }

    /**
     * Applies the player's chosen trim to the armor they are currently wearing.
     * Called after every kit give so the trim survives respawns.
     */
    private me.pafias.pffa.battlepass.BattlePassManager battlePass() {
        return plugin.getSM().getBattlePassManager();
    }

    /** One pattern earned in the battle pass. */
    private boolean unlockedTrim(UUID uuid, String patternKey) {
        final me.pafias.pffa.battlepass.BattlePassManager bp = battlePass();
        return bp != null && bp.hasUnlocked(uuid, me.pafias.pffa.battlepass.BattlePassManager.RewardType.COSMETIC,
                me.pafias.pffa.battlepass.BattlePassManager.TRIM_PREFIX + pathOf(patternKey));
    }

    /** Operators, or players who got this pattern from the battle pass or /trims give. */
    private boolean canUseTrim(Player player, String patternKey) {
        if (player.isOp() || unlockedTrim(player.getUniqueId(), patternKey)) return true;
        final PlayerCosmetics pc = players.get(player.getUniqueId());
        return pc != null && pc.ownedTrims.contains(patternKey);
    }

    /** Short names of all trim patterns, as used in /trims give. */
    public List<String> trimNames() {
        final List<String> names = new ArrayList<>();
        for (TrimPattern pattern : Registry.TRIM_PATTERN)
            names.add(pathOf(keyOf(pattern)));
        return names;
    }

    @Nullable
    private static String trimKey(String name) {
        final TrimPattern pattern = lookupPattern(name.toLowerCase(Locale.ROOT));
        return pattern == null ? null : keyOf(pattern);
    }

    public boolean grantTrim(UUID uuid, String name) {
        final String key = trimKey(name);
        if (key == null) return false;
        data(uuid).ownedTrims.add(key);
        savePlayers();
        return true;
    }

    public boolean revokeTrim(UUID uuid, String name) {
        final String key = trimKey(name);
        if (key == null) return false;
        final PlayerCosmetics pc = data(uuid);
        pc.ownedTrims.remove(key);
        if (key.equals(pc.trimPattern) && !unlockedTrim(uuid, key)) {
            final Player online = Bukkit.getPlayer(uuid);
            if (online == null || !online.isOp()) {
                pc.trimPattern = null;
                pc.trimMaterial = null;
                if (online != null) removeTrimsFromWorn(online);
            }
        }
        savePlayers();
        return true;
    }

    /** True if the player has this trim pattern (given by an admin, a case or the battle pass). */
    public boolean ownsTrim(UUID uuid, String name) {
        final String key = trimKey(name);
        if (key == null) return false;
        if (unlockedTrim(uuid, key)) return true;
        final PlayerCosmetics pc = players.get(uuid);
        return pc != null && pc.ownedTrims.contains(key);
    }

    public void applyTrims(Player player) {
        final PlayerCosmetics pc = players.get(player.getUniqueId());
        if (pc == null || pc.trimPattern == null || !canUseTrim(player, pc.trimPattern)) return;
        final TrimPattern pattern = lookupPattern(pc.trimPattern);
        final TrimMaterial material = lookupMaterial(pc.trimMaterial);
        if (pattern == null || material == null) return;
        final ItemStack[] armor = player.getInventory().getArmorContents();
        boolean changed = false;
        for (ItemStack piece : armor) {
            if (piece == null) continue;
            final ItemMeta meta = piece.getItemMeta();
            if (meta instanceof ArmorMeta armorMeta) {
                armorMeta.setTrim(new ArmorTrim(material, pattern));
                piece.setItemMeta(armorMeta);
                changed = true;
            }
        }
        if (changed)
            player.getInventory().setArmorContents(armor);
    }

    private void removeTrimsFromWorn(Player player) {
        final ItemStack[] armor = player.getInventory().getArmorContents();
        for (ItemStack piece : armor) {
            if (piece == null) continue;
            final ItemMeta meta = piece.getItemMeta();
            if (meta instanceof ArmorMeta armorMeta && armorMeta.getTrim() != null) {
                armorMeta.setTrim(null);
                piece.setItemMeta(armorMeta);
            }
        }
        player.getInventory().setArmorContents(armor);
    }

    public void openTrimMenu(Player player) {
        final List<TrimPattern> patterns = new ArrayList<>();
        for (TrimPattern pattern : Registry.TRIM_PATTERN)
            patterns.add(pattern);

        final MenuHolder holder = new MenuHolder(MenuType.TRIM_PATTERN, null);
        final int size = 54;
        holder.inventory = Bukkit.createInventory(holder, size, legacy("&8Armor trims: choose a pattern"));
        final PlayerCosmetics pc = players.get(player.getUniqueId());

        int slot = 0;
        for (TrimPattern pattern : patterns) {
            if (slot >= 45) break;
            final String key = keyOf(pattern);
            final boolean usable = canUseTrim(player, key);
            final ItemStack item = new ItemStack(usable ? patternIcon(key) : Material.GRAY_DYE);
            final ItemMeta meta = item.getItemMeta();
            meta.displayName(legacy((usable ? "&b" : "&7") + prettify(pathOf(key))));
            final List<Component> lore = new ArrayList<>();
            lore.add(legacy(usable ? "&7Click to choose a material" : "&cLocked: you don't have this trim"));
            if (usable && pc != null && key.equals(pc.trimPattern))
                lore.add(legacy("&aCurrently selected"));
            meta.lore(lore);
            item.setItemMeta(meta);
            holder.inventory.setItem(slot, item);
            holder.slots.put(slot, key);
            slot++;
        }
        holder.inventory.setItem(49, simpleItem(Material.BARRIER, "&cRemove trim", "&7Take the trim off your armor"));
        holder.slots.put(49, REMOVE);
        player.openInventory(holder.inventory);
    }

    private void openMaterialMenu(Player player, String patternKey) {
        final TrimPattern pattern = lookupPattern(patternKey);
        if (pattern == null) return;
        if (!canUseTrim(player, patternKey)) {
            player.sendMessage(color("&cYou don't have this trim."));
            return;
        }
        final MenuHolder holder = new MenuHolder(MenuType.TRIM_MATERIAL, patternKey);
        holder.inventory = Bukkit.createInventory(holder, 27,
                legacy("&8" + prettify(pathOf(patternKey)) + ": choose a material"));
        final PlayerCosmetics pc = players.get(player.getUniqueId());

        int slot = 0;
        for (TrimMaterial material : Registry.TRIM_MATERIAL) {
            if (slot >= 18) break;
            final String key = keyOf(material);
            // The icon is a real chainmail chestplate with this trim, so players see the actual colour
            final ItemStack item = new ItemStack(Material.CHAINMAIL_CHESTPLATE);
            final ItemMeta meta = item.getItemMeta();
            if (meta instanceof ArmorMeta armorMeta)
                armorMeta.setTrim(new ArmorTrim(material, pattern));
            meta.displayName(legacy("&b" + prettify(pathOf(key))));
            final List<Component> lore = new ArrayList<>();
            lore.add(legacy("&7Click to apply"));
            if (pc != null && patternKey.equals(pc.trimPattern) && key.equals(pc.trimMaterial))
                lore.add(legacy("&aCurrently selected"));
            meta.lore(lore);
            item.setItemMeta(meta);
            holder.inventory.setItem(slot, item);
            holder.slots.put(slot, key);
            slot++;
        }
        holder.inventory.setItem(22, simpleItem(Material.ARROW, "&eBack", "&7Return to the pattern list"));
        holder.slots.put(22, BACK);
        player.openInventory(holder.inventory);
    }

    private void selectTrim(Player player, String patternKey, String materialKey) {
        if (!canUseTrim(player, patternKey)) return;
        final PlayerCosmetics pc = data(player.getUniqueId());
        pc.trimPattern = patternKey;
        pc.trimMaterial = materialKey;
        savePlayers();
        applyTrims(player);
        player.sendMessage(color("&6[Trims] &fSelected &b" + prettify(pathOf(patternKey)) + " &f/ &b" + prettify(pathOf(materialKey))
                + "&f. It is applied to your armor now and every time you get a kit."));
    }

    public void clearTrim(Player player) {
        final PlayerCosmetics pc = data(player.getUniqueId());
        final boolean hadTrim = pc.trimPattern != null;
        pc.trimPattern = null;
        pc.trimMaterial = null;
        savePlayers();
        if (hadTrim) removeTrimsFromWorn(player);
        player.sendMessage(color("&6[Trims] &fTrim removed."));
    }

    // ------------------------------------------------------------------ tags

    public List<Tag> getTags() {
        return new ArrayList<>(tags.values());
    }

    @Nullable
    public Tag getTag(String id) {
        return id == null ? null : tags.get(id.toLowerCase(Locale.ROOT));
    }

    public static boolean isValidId(String id) {
        return id.matches("[a-zA-Z0-9_\\-]{1,32}");
    }

    public boolean createTag(String id, String display) {
        id = id.toLowerCase(Locale.ROOT);
        if (!isValidId(id) || tags.containsKey(id)) return false;
        tags.put(id, new Tag(id, display, "", ""));
        saveTags();
        return true;
    }

    public boolean deleteTag(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (tags.remove(id) == null) return false;
        for (PlayerCosmetics pc : players.values()) {
            if (id.equals(pc.tag)) pc.tag = null;
            pc.ownedTags.remove(id);
        }
        saveTags();
        savePlayers();
        return true;
    }

    public boolean setDisplay(String id, String display) {
        final Tag old = getTag(id);
        if (old == null) return false;
        tags.put(old.id(), new Tag(old.id(), display, old.permission(), old.description()));
        saveTags();
        return true;
    }

    public boolean setPermission(String id, String permission) {
        final Tag old = getTag(id);
        if (old == null) return false;
        tags.put(old.id(), new Tag(old.id(), old.display(), permission == null ? "" : permission, old.description()));
        saveTags();
        return true;
    }

    public boolean setDescription(String id, String description) {
        final Tag old = getTag(id);
        if (old == null) return false;
        tags.put(old.id(), new Tag(old.id(), old.display(), old.permission(), description));
        saveTags();
        return true;
    }

    public boolean grant(UUID uuid, String id) {
        final Tag tag = getTag(id);
        if (tag == null) return false;
        data(uuid).ownedTags.add(tag.id());
        savePlayers();
        return true;
    }

    public boolean revoke(UUID uuid, String id) {
        final Tag tag = getTag(id);
        if (tag == null) return false;
        final PlayerCosmetics pc = data(uuid);
        pc.ownedTags.remove(tag.id());
        if (tag.id().equals(pc.tag)) pc.tag = null;
        savePlayers();
        return true;
    }

    /** True if the player has this tag (given by an admin, a case or the battle pass). */
    public boolean ownsTag(UUID uuid, String id) {
        final Tag tag = getTag(id);
        if (tag == null) return false;
        final me.pafias.pffa.battlepass.BattlePassManager bp = battlePass();
        if (bp != null && bp.hasUnlocked(uuid, me.pafias.pffa.battlepass.BattlePassManager.RewardType.COSMETIC, tag.id())) return true;
        final PlayerCosmetics pc = players.get(uuid);
        return pc != null && pc.ownedTags.contains(tag.id());
    }

    /**
     * A tag is available when it has no permission set, the player has that permission, or an admin granted it.
     */
    public boolean canUse(Player player, Tag tag) {
        final me.pafias.pffa.battlepass.BattlePassManager bp = battlePass();
        if (bp != null && bp.hasUnlocked(player.getUniqueId(), me.pafias.pffa.battlepass.BattlePassManager.RewardType.COSMETIC, tag.id())) return true;
        final PlayerCosmetics pc = players.get(player.getUniqueId());
        if (pc != null && pc.ownedTags.contains(tag.id())) return true; // given with /tags give
        if (!player.isOp()) return false; // other tags are for admins (operators) only
        return !tag.hasPermission() || player.hasPermission(tag.permission());
    }

    public boolean equip(Player player, String id) {
        final Tag tag = getTag(id);
        if (tag == null || !canUse(player, tag)) return false;
        data(player.getUniqueId()).tag = tag.id();
        savePlayers();
        return true;
    }

    public void unequip(Player player) {
        final PlayerCosmetics pc = players.get(player.getUniqueId());
        if (pc == null || pc.tag == null) return;
        pc.tag = null;
        savePlayers();
    }

    /**
     * @return the tag the player currently wears, or null (none, deleted, or no longer allowed)
     */
    @Nullable
    public Tag getEquippedTag(Player player) {
        final PlayerCosmetics pc = players.get(player.getUniqueId());
        if (pc == null || pc.tag == null) return null;
        final Tag tag = tags.get(pc.tag);
        if (tag == null || !canUse(player, tag)) return null;
        return tag;
    }

    /**
     * Colored tag text for placeholders, empty if the player has no tag.
     */
    public String getEquippedTagDisplay(Player player) {
        final Tag tag = getEquippedTag(player);
        return tag == null ? "" : color(tag.display());
    }

    public void openTagMenu(Player player) {
        final MenuHolder holder = new MenuHolder(MenuType.TAGS, null);
        final int tagCount = Math.min(tags.size(), 53);
        final int size = Math.max(9, ((tagCount + 1 + 8) / 9) * 9);
        holder.inventory = Bukkit.createInventory(holder, size, legacy("&8Tags / titles"));
        final PlayerCosmetics pc = players.get(player.getUniqueId());

        int slot = 0;
        for (Tag tag : tags.values()) {
            if (slot >= 53) break;
            final boolean usable = canUse(player, tag);
            final ItemStack item = new ItemStack(usable ? Material.NAME_TAG : Material.GRAY_DYE);
            final ItemMeta meta = item.getItemMeta();
            meta.displayName(legacy(tag.display()));
            final List<Component> lore = new ArrayList<>();
            if (tag.description() != null && !tag.description().isBlank())
                lore.add(legacy("&7" + tag.description()));
            if (pc != null && tag.id().equals(pc.tag) && usable)
                lore.add(legacy("&aCurrently equipped"));
            else if (usable)
                lore.add(legacy("&eClick to equip"));
            else
                lore.add(legacy("&cYou don't have this tag"));
            meta.lore(lore);
            item.setItemMeta(meta);
            holder.inventory.setItem(slot, item);
            holder.slots.put(slot, tag.id());
            slot++;
        }
        holder.inventory.setItem(size - 1, simpleItem(Material.BARRIER, "&cNo tag", "&7Remove your current tag"));
        holder.slots.put(size - 1, REMOVE);
        player.openInventory(holder.inventory);
    }

    // ------------------------------------------------------------------ listeners

    private static ItemStack simpleItem(Material material, String name, String lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        meta.lore(List.of(legacy(lore)));
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final String value = holder.slots.get(event.getSlot());
        if (value == null) return;

        switch (holder.type) {
            case TRIM_PATTERN -> {
                if (REMOVE.equals(value)) {
                    player.closeInventory();
                    clearTrim(player);
                } else {
                    openMaterialMenu(player, value);
                }
            }
            case TRIM_MATERIAL -> {
                if (BACK.equals(value)) {
                    openTrimMenu(player);
                } else {
                    player.closeInventory();
                    selectTrim(player, holder.pattern, value);
                }
            }
            case TAGS -> {
                if (REMOVE.equals(value)) {
                    unequip(player);
                    player.closeInventory();
                    player.sendMessage(color("&6[Tags] &fTag removed."));
                } else if (equip(player, value)) {
                    player.closeInventory();
                    player.sendMessage(color("&6[Tags] &fEquipped " + getEquippedTagDisplay(player) + "&f."));
                } else {
                    player.sendMessage(color("&cYou cannot use this tag."));
                }
            }
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MenuHolder)
            event.setCancelled(true);
    }

    /**
     * Prefixes chat messages with the player's tag. Can be disabled with tags.chat_prefix: false
     * (e.g. when a chat plugin already uses the %ffa_tag% placeholder).
     */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!plugin.getConfig().getBoolean("tags.chat_prefix", false)) return;
        if (plugin.getSM().getDisguiseManager() != null && plugin.getSM().getDisguiseManager().isDisguised(event.getPlayer())) return;
        final Tag tag = getEquippedTag(event.getPlayer());
        if (tag == null) return;
        event.setFormat(color(tag.display()).replace("%", "%%") + ChatColor.RESET + " " + event.getFormat());
    }

}
