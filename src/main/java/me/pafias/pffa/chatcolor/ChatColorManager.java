package me.pafias.pffa.chatcolor;

import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * /chatcolor: every player can pick the colour of their chat messages.
 * <ul>
 *     <li>The 16 vanilla colours are free for everybody (individual ones can be locked with
 *     {@code chatcolor.permission_required}, they then need {@code ffa.chatcolor.<name>}).</li>
 *     <li>Hex colours need {@code ffa.chatcolor.hex}, bold / italic need {@code ffa.chatcolor.format}.</li>
 * </ul>
 * Selections are stored in {@code chatcolors.yml}.
 */
public class ChatColorManager implements Listener {

    public record ColorEntry(String name, char code, Material icon) {
    }

    public static final List<ColorEntry> COLORS = List.of(
            new ColorEntry("black", '0', Material.BLACK_WOOL),
            new ColorEntry("dark_blue", '1', Material.BLUE_WOOL),
            new ColorEntry("dark_green", '2', Material.GREEN_WOOL),
            new ColorEntry("dark_aqua", '3', Material.CYAN_WOOL),
            new ColorEntry("dark_red", '4', Material.RED_WOOL),
            new ColorEntry("dark_purple", '5', Material.PURPLE_WOOL),
            new ColorEntry("gold", '6', Material.ORANGE_WOOL),
            new ColorEntry("gray", '7', Material.LIGHT_GRAY_WOOL),
            new ColorEntry("dark_gray", '8', Material.GRAY_WOOL),
            new ColorEntry("blue", '9', Material.LIGHT_BLUE_WOOL),
            new ColorEntry("green", 'a', Material.LIME_WOOL),
            new ColorEntry("aqua", 'b', Material.LIGHT_BLUE_CONCRETE),
            new ColorEntry("red", 'c', Material.RED_CONCRETE),
            new ColorEntry("light_purple", 'd', Material.MAGENTA_WOOL),
            new ColorEntry("yellow", 'e', Material.YELLOW_WOOL),
            new ColorEntry("white", 'f', Material.WHITE_WOOL)
    );

    private static final class Data {
        String color; // colour name from COLORS, or "#RRGGBB"
        boolean bold;
        boolean italic;
        /** Colours / "hex" / "format" given with /chatcolor give. */
        final java.util.Set<String> owned = ConcurrentHashMap.newKeySet();

        /** No colour or format chosen (what the player is currently using). */
        boolean isEmpty() {
            return color == null && !bold && !italic;
        }

        /** Nothing to store at all (no choice and nothing given). */
        boolean isBlank() {
            return isEmpty() && owned.isEmpty();
        }
    }

    private static final class MenuHolder implements InventoryHolder {
        final Map<Integer, String> slots = new HashMap<>();
        Inventory inventory;

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private static final String BOLD = "__bold__";
    private static final String ITALIC = "__italic__";
    private static final String RESET = "__reset__";
    private static final String HEX = "__hex__";

    private final pFFA plugin;
    private final File file;
    private final Map<UUID, Data> players = new ConcurrentHashMap<>();

    public ChatColorManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "chatcolors.yml");
        load();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ helpers

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static String prettify(String key) {
        final StringBuilder builder = new StringBuilder();
        for (String part : key.split("_")) {
            if (part.isEmpty()) continue;
            if (builder.length() > 0) builder.append(' ');
            builder.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return builder.toString();
    }

    @Nullable
    public static ColorEntry findColor(String input) {
        if (input == null) return null;
        final String in = input.toLowerCase(Locale.ROOT).replace("&", "").replace("-", "_").replace(" ", "_");
        if (in.isEmpty()) return null;
        for (ColorEntry entry : COLORS) {
            if (entry.name().equals(in)) return entry;
            if (in.length() == 1 && entry.code() == in.charAt(0)) return entry;
        }
        // a few common aliases
        return switch (in) {
            case "grey" -> findColor("gray");
            case "dark_grey" -> findColor("dark_gray");
            case "purple" -> findColor("dark_purple");
            case "pink" -> findColor("light_purple");
            case "orange" -> findColor("gold");
            case "cyan" -> findColor("dark_aqua");
            case "lime" -> findColor("green");
            default -> null;
        };
    }

    public static boolean isHex(String input) {
        return input != null && input.matches("#[0-9a-fA-F]{6}");
    }

    private Data data(UUID uuid) {
        return players.computeIfAbsent(uuid, ignored -> new Data());
    }

    // ------------------------------------------------------------------ permissions

    private boolean unlocked(Player player, String value) {
        final Data own = players.get(player.getUniqueId());
        if (own != null && own.owned.contains(value)) return true; // /chatcolor give
        final me.pafias.pffa.battlepass.BattlePassManager bp = plugin.getSM().getBattlePassManager();
        return bp != null && bp.hasUnlocked(player.getUniqueId(), me.pafias.pffa.battlepass.BattlePassManager.RewardType.CHATCOLOR, value);
    }

    /**
     * Every colour is locked: a player needs to own it (case, /chatcolor give, battle pass) or have the permission
     * {@code ffa.chatcolor.<name>} (e.g. for a donator rank).
     */
    public boolean canUseColor(Player player, ColorEntry entry) {
        if (unlocked(player, entry.name())) return true;
        return player.hasPermission("ffa.chatcolor." + entry.name());
    }

    public boolean canUseHex(Player player) {
        return player.hasPermission("ffa.chatcolor.hex") || unlocked(player, "hex");
    }

    public boolean canUseFormat(Player player) {
        return player.hasPermission("ffa.chatcolor.format") || unlocked(player, "format");
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        players.clear();
        if (!file.exists()) return;
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        final ConfigurationSection section = config.getConfigurationSection("players");
        if (section == null) return;
        for (String key : section.getKeys(false)) {
            final UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            final ConfigurationSection s = section.getConfigurationSection(key);
            if (s == null) continue;
            final Data data = new Data();
            data.color = s.getString("color");
            data.bold = s.getBoolean("bold", false);
            data.italic = s.getBoolean("italic", false);
            data.owned.addAll(s.getStringList("owned"));
            if (!data.isBlank()) players.put(uuid, data);
        }
    }

    private synchronized void save() {
        final YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, Data> entry : players.entrySet()) {
            final Data data = entry.getValue();
            if (data.isBlank()) continue;
            final String path = "players." + entry.getKey();
            config.set(path + ".color", data.color);
            config.set(path + ".bold", data.bold);
            config.set(path + ".italic", data.italic);
            config.set(path + ".owned", new ArrayList<>(data.owned));
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save chatcolors.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void shutdown() {
        save();
    }

    // ------------------------------------------------------------------ API

    /**
     * @return the colour / format codes put in front of the player's chat messages (section-sign codes), or "" if none
     */
    public String getPrefix(Player player) {
        final Data data = players.get(player.getUniqueId());
        if (data == null || data.isEmpty()) return "";
        final StringBuilder prefix = new StringBuilder();
        if (data.color != null) {
            if (isHex(data.color)) {
                if (canUseHex(player))
                    prefix.append(net.md_5.bungee.api.ChatColor.of(data.color).toString());
            } else {
                final ColorEntry entry = findColor(data.color);
                if (entry != null && canUseColor(player, entry))
                    prefix.append('\u00a7').append(entry.code());
            }
        }
        if (canUseFormat(player)) {
            if (data.bold) prefix.append("\u00a7l");
            if (data.italic) prefix.append("\u00a7o");
        }
        return prefix.toString();
    }

    public boolean hasColor(Player player) {
        return !getPrefix(player).isEmpty();
    }

    /**
     * Sets a colour from a name / code / #hex.
     *
     * @return null on success, otherwise an error message
     */
    @Nullable
    public String setColor(Player player, String input) {
        if (isHex(input)) {
            if (!canUseHex(player)) return "You don't have permission to use hex colours.";
            data(player.getUniqueId()).color = input.toUpperCase(Locale.ROOT);
            save();
            return null;
        }
        final ColorEntry entry = findColor(input);
        if (entry == null) return "Unknown colour. Use /chatcolor to open the menu.";
        if (!canUseColor(player, entry)) return "You don't have permission to use this colour.";
        data(player.getUniqueId()).color = entry.name();
        save();
        return null;
    }

    /**
     * @return null on success, otherwise an error message
     */
    @Nullable
    public String toggleBold(Player player) {
        if (!canUseFormat(player)) return "You don't have permission to use bold / italic chat.";
        final Data data = data(player.getUniqueId());
        data.bold = !data.bold;
        save();
        return null;
    }

    @Nullable
    public String toggleItalic(Player player) {
        if (!canUseFormat(player)) return "You don't have permission to use bold / italic chat.";
        final Data data = data(player.getUniqueId());
        data.italic = !data.italic;
        save();
        return null;
    }

    public boolean isBold(Player player) {
        final Data data = players.get(player.getUniqueId());
        return data != null && data.bold;
    }

    public boolean isItalic(Player player) {
        final Data data = players.get(player.getUniqueId());
        return data != null && data.italic;
    }

    public void reset(Player player) {
        final Data data = players.get(player.getUniqueId());
        if (data == null) return;
        data.color = null; // what was given with /chatcolor give stays
        data.bold = false;
        data.italic = false;
        if (data.isBlank()) players.remove(player.getUniqueId());
        save();
    }

    /** Value used by /chatcolor give|take: a colour name, "hex" or "format". Null if unknown. */
    @Nullable
    private static String ownedKey(String name) {
        if (name == null) return null;
        final String in = name.toLowerCase(Locale.ROOT);
        if (in.equals("hex") || in.equals("format")) return in;
        final ColorEntry entry = findColor(in);
        return entry == null ? null : entry.name();
    }

    /** /chatcolor give: a colour, "hex" (custom colours) or "format" (bold / italic). */
    public boolean grant(UUID uuid, String name) {
        final String key = ownedKey(name);
        if (key == null) return false;
        data(uuid).owned.add(key);
        save();
        return true;
    }

    /** /chatcolor take */
    public boolean revoke(UUID uuid, String name) {
        final String key = ownedKey(name);
        if (key == null) return false;
        final Data data = players.get(uuid);
        if (data != null) {
            data.owned.remove(key);
            if (data.isBlank()) players.remove(uuid);
            save();
        }
        return true;
    }

    /** True if the colour (or "hex" / "format") was given to the player. */
    public boolean owns(UUID uuid, String name) {
        final String key = ownedKey(name);
        final Data data = players.get(uuid);
        return key != null && data != null && data.owned.contains(key);
    }

    /** What /chatcolor give accepts. */
    public List<String> giveNames() {
        final List<String> list = colorNames();
        list.add("hex");
        list.add("format");
        return list;
    }

    /**
     * Short, readable description of the current setting, e.g. "Aqua, bold" or "#FF8800".
     */
    public String describe(Player player) {
        final Data data = players.get(player.getUniqueId());
        if (data == null || data.isEmpty()) return "default";
        final List<String> parts = new ArrayList<>();
        if (data.color != null) {
            if (isHex(data.color)) parts.add(data.color);
            else parts.add(prettify(data.color));
        }
        if (data.bold) parts.add("bold");
        if (data.italic) parts.add("italic");
        return String.join(", ", parts);
    }

    public List<String> colorNames() {
        final List<String> list = new ArrayList<>();
        for (ColorEntry entry : COLORS) list.add(entry.name());
        return list;
    }

    // ------------------------------------------------------------------ menu

    public void openMenu(Player player) {
        final MenuHolder holder = new MenuHolder();
        holder.inventory = Bukkit.createInventory(holder, 27, legacy("&8Chat colour"));
        final Data data = players.get(player.getUniqueId());

        int slot = 0;
        for (ColorEntry entry : COLORS) {
            final boolean usable = canUseColor(player, entry);
            final ItemStack item = new ItemStack(usable ? entry.icon() : Material.GRAY_DYE);
            final ItemMeta meta = item.getItemMeta();
            meta.displayName(legacy("&" + entry.code() + prettify(entry.name())));
            final List<Component> lore = new ArrayList<>();
            lore.add(legacy("&" + entry.code() + "This is how your messages will look"));
            if (!usable)
                lore.add(legacy("&cYou don't have this colour"));
            else if (data != null && entry.name().equals(data.color))
                lore.add(legacy("&aCurrently selected"));
            else
                lore.add(legacy("&eClick to select"));
            meta.lore(lore);
            item.setItemMeta(meta);
            holder.inventory.setItem(slot, item);
            holder.slots.put(slot, entry.name());
            slot++;
        }

        final boolean formats = canUseFormat(player);
        holder.inventory.setItem(18, toggleItem(Material.IRON_INGOT, "&lBold", formats, data != null && data.bold));
        holder.slots.put(18, BOLD);
        holder.inventory.setItem(19, toggleItem(Material.FEATHER, "&oItalic", formats, data != null && data.italic));
        holder.slots.put(19, ITALIC);

        final ItemStack hex = new ItemStack(canUseHex(player) ? Material.NAME_TAG : Material.GRAY_DYE);
        final ItemMeta hexMeta = hex.getItemMeta();
        hexMeta.displayName(legacy("&dCustom hex colour"));
        hexMeta.lore(List.of(canUseHex(player)
                        ? legacy("&7Type &f/chatcolor #RRGGBB")
                        : legacy("&cYou don't have access to hex colours"),
                legacy("&7Example: &f/chatcolor #FF8800")));
        hex.setItemMeta(hexMeta);
        holder.inventory.setItem(22, hex);
        holder.slots.put(22, HEX);

        final ItemStack reset = new ItemStack(Material.BARRIER);
        final ItemMeta resetMeta = reset.getItemMeta();
        resetMeta.displayName(legacy("&cReset"));
        resetMeta.lore(List.of(legacy("&7Back to the default chat colour")));
        reset.setItemMeta(resetMeta);
        holder.inventory.setItem(26, reset);
        holder.slots.put(26, RESET);

        player.openInventory(holder.inventory);
    }

    private static ItemStack toggleItem(Material material, String title, boolean allowed, boolean enabled) {
        final ItemStack item = new ItemStack(allowed ? material : Material.GRAY_DYE);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy("&f" + title));
        if (!allowed)
            meta.lore(List.of(legacy("&cYou don't have access to this format")));
        else
            meta.lore(List.of(legacy(enabled ? "&aEnabled &7- click to disable" : "&cDisabled &7- click to enable")));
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

        switch (value) {
            case RESET -> {
                reset(player);
                player.closeInventory();
                player.sendMessage(c("&6[ChatColor] &fChat colour reset."));
            }
            case HEX -> {
                player.closeInventory();
                player.sendMessage(c(canUseHex(player)
                        ? "&6[ChatColor] &fType &b/chatcolor #RRGGBB &fwith your colour, e.g. &b/chatcolor #FF8800&f."
                        : "&cYou don't have permission to use hex colours."));
            }
            case BOLD, ITALIC -> {
                final String error = value.equals(BOLD) ? toggleBold(player) : toggleItalic(player);
                if (error != null) {
                    player.sendMessage(c("&c" + error));
                } else {
                    openMenu(player); // refresh
                }
            }
            default -> {
                final String error = setColor(player, value);
                if (error != null) {
                    player.sendMessage(c("&c" + error));
                } else {
                    player.closeInventory();
                    final String prefix = getPrefix(player);
                    player.sendMessage(prefix.isEmpty()
                            ? c("&6[ChatColor] &fChat colour set.")
                            : c("&6[ChatColor] &fChat colour set: ") + prefix + describe(player));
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
     * Puts the colour codes in front of the message. The permissions are checked on every message,
     * so a colour that was removed from a player stops working immediately.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!plugin.getConfig().getBoolean("chatcolor.enabled", true)) return;
        if (plugin.getSM().getDisguiseManager() != null && plugin.getSM().getDisguiseManager().isDisguised(event.getPlayer())) return;
        final String prefix = getPrefix(event.getPlayer());
        if (prefix.isEmpty()) return;
        event.setMessage(prefix + event.getMessage());
    }

}
