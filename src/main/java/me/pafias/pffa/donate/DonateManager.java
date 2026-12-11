package me.pafias.pffa.donate;

import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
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
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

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
 * /rank (/donate): a menu with 3 donates. Clicking one sends the Discord link to the chat.
 * /rank admin: admin panel (operators only) where the name / description of every donate and the link can be changed.
 * Everything is stored in {@code donates.yml}. Colour codes with '&' work everywhere,
 * '|' in a description starts a new line.
 */
public class DonateManager implements Listener {

    public static final int DONATE_COUNT = 3;
    private static final String PREFIX = "&6[Donate] &f";
    private static final int[] DONATE_SLOTS = {11, 13, 15};
    private static final int LINK_SLOT = 22;

    public static final class Donate {
        private final int id;
        private String name;
        private String description;
        private final Material icon;

        Donate(int id, String name, String description, Material icon) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.icon = icon;
        }

        public int id() {
            return id;
        }

        public String name() {
            return name;
        }

        public String description() {
            return description;
        }

        public Material icon() {
            return icon;
        }
    }

    private enum MenuType {PLAYER, ADMIN}

    private static final class MenuHolder implements InventoryHolder {
        final MenuType type;
        final Map<Integer, Integer> slots = new HashMap<>(); // slot -> donate id
        Inventory inventory;

        MenuHolder(MenuType type) {
            this.type = type;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private enum Field {NAME, DESCRIPTION, LINK}

    private record Pending(Field field, int donateId) {
    }

    private final pFFA plugin;
    private final File file;
    private final Map<Integer, Donate> donates = new HashMap<>();
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private String link = "https://discord.gg/CHANGE_ME";

    public DonateManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "donates.yml");
        load();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ helpers

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static String c(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private static boolean validLink(String text) {
        final String lower = text.toLowerCase(Locale.ROOT);
        return (lower.startsWith("https://") || lower.startsWith("http://")) && !text.contains(" ");
    }

    // ------------------------------------------------------------------ storage

    private void defaults() {
        donates.put(1, new Donate(1, "&e&lVIP", "&7You can change the name and description|&7in the admin panel: /rank admin", Material.GOLD_INGOT));
        donates.put(2, new Donate(2, "&b&lPREMIUM", "&7You can change the name and description|&7in the admin panel: /rank admin", Material.DIAMOND));
        donates.put(3, new Donate(3, "&d&lLEGEND", "&7You can change the name and description|&7in the admin panel: /rank admin", Material.NETHER_STAR));
    }

    private void load() {
        donates.clear();
        defaults();
        if (!file.exists()) {
            save();
            return;
        }
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        final String savedLink = config.getString("discord");
        if (savedLink != null && !savedLink.isBlank()) link = savedLink;
        final ConfigurationSection section = config.getConfigurationSection("donates");
        if (section == null) return;
        for (Donate donate : donates.values()) {
            final String path = String.valueOf(donate.id);
            if (!section.isConfigurationSection(path)) continue;
            donate.name = section.getString(path + ".name", donate.name);
            donate.description = section.getString(path + ".description", donate.description);
        }
    }

    private synchronized void save() {
        final YamlConfiguration config = new YamlConfiguration();
        config.set("discord", link);
        for (Donate donate : donates.values()) {
            config.set("donates." + donate.id + ".name", donate.name);
            config.set("donates." + donate.id + ".description", donate.description);
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save donates.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    // ------------------------------------------------------------------ API

    public Donate get(int id) {
        return donates.get(id);
    }

    public String getLink() {
        return link;
    }

    /** @return false if the link is not an http(s) link */
    public boolean setLink(String newLink) {
        if (!validLink(newLink)) return false;
        link = newLink;
        save();
        return true;
    }

    public boolean setName(int id, String name) {
        final Donate donate = donates.get(id);
        if (donate == null || name.isBlank()) return false;
        donate.name = name;
        save();
        return true;
    }

    public boolean setDescription(int id, String description) {
        final Donate donate = donates.get(id);
        if (donate == null || description.isBlank()) return false;
        donate.description = description;
        save();
        return true;
    }

    // ------------------------------------------------------------------ menus

    private List<Component> descriptionLines(Donate donate) {
        final List<Component> lines = new ArrayList<>();
        for (String line : donate.description.split("\\|"))
            lines.add(legacy("&7" + line.trim()));
        return lines;
    }

    private ItemStack icon(Material material, String name, List<Component> lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    /** The menu every player sees: 3 donates, a click sends the Discord link. */
    public void openMenu(Player player) {
        final MenuHolder holder = new MenuHolder(MenuType.PLAYER);
        holder.inventory = Bukkit.createInventory(holder, 27, legacy("&8Donate / Ranks"));
        for (int i = 0; i < DONATE_COUNT; i++) {
            final Donate donate = donates.get(i + 1);
            final List<Component> lore = new ArrayList<>(descriptionLines(donate));
            lore.add(Component.empty());
            lore.add(legacy("&eClick to get the Discord link"));
            holder.inventory.setItem(DONATE_SLOTS[i], icon(donate.icon, donate.name, lore));
            holder.slots.put(DONATE_SLOTS[i], donate.id);
        }
        player.openInventory(holder.inventory);
    }

    /** The admin panel (operators only): edit names, descriptions and the Discord link. */
    public void openAdminPanel(Player player) {
        if (!player.isOp()) {
            player.sendMessage(c("&cAdmins only."));
            return;
        }
        final MenuHolder holder = new MenuHolder(MenuType.ADMIN);
        holder.inventory = Bukkit.createInventory(holder, 27, legacy("&4Donate: admin panel"));
        for (int i = 0; i < DONATE_COUNT; i++) {
            final Donate donate = donates.get(i + 1);
            final List<Component> lore = new ArrayList<>(descriptionLines(donate));
            lore.add(Component.empty());
            lore.add(legacy("&eLeft-click &7- change the name"));
            lore.add(legacy("&eRight-click &7- change the description"));
            holder.inventory.setItem(DONATE_SLOTS[i], icon(donate.icon, donate.name, lore));
            holder.slots.put(DONATE_SLOTS[i], donate.id);
        }
        holder.inventory.setItem(LINK_SLOT, icon(Material.WRITABLE_BOOK, "&9Discord link",
                List.of(legacy("&7" + link), Component.empty(), legacy("&eClick to change"))));
        holder.slots.put(LINK_SLOT, 0);
        player.openInventory(holder.inventory);
    }

    private void sendLink(Player player, Donate donate) {
        player.sendMessage(c(PREFIX + "You chose: " + donate.name));
        player.sendMessage(Component.text("Discord: ", NamedTextColor.GOLD)
                .append(Component.text(link, NamedTextColor.AQUA)
                        .decorate(TextDecoration.UNDERLINED)
                        .clickEvent(ClickEvent.openUrl(link))));
    }

    private void askInput(Player player, Field field, int donateId) {
        pending.put(player.getUniqueId(), new Pending(field, donateId));
        player.closeInventory();
        final String what = switch (field) {
            case NAME -> "the new name of donate &b#" + donateId;
            case DESCRIPTION -> "the new description of donate &b#" + donateId + " &7(| = new line)";
            case LINK -> "the new Discord link (https://...)";
        };
        player.sendMessage(c(PREFIX + "Type in chat " + what + "&f."));
        player.sendMessage(c("&7You can use colour codes with the ampersand. Type &ccancel&7 to cancel."));
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final Integer id = holder.slots.get(event.getSlot());
        if (id == null) return;

        if (holder.type == MenuType.PLAYER) {
            final Donate donate = donates.get(id);
            if (donate == null) return;
            player.closeInventory();
            sendLink(player, donate);
            return;
        }

        // admin panel
        if (!player.isOp()) {
            player.closeInventory();
            return;
        }
        if (id == 0) {
            askInput(player, Field.LINK, 0);
        } else if (event.getClick() == ClickType.RIGHT || event.getClick() == ClickType.SHIFT_RIGHT) {
            askInput(player, Field.DESCRIPTION, id);
        } else {
            askInput(player, Field.NAME, id);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof MenuHolder)
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final Pending request = pending.remove(player.getUniqueId());
        if (request == null) return;
        event.setCancelled(true);
        final String message = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (!player.isOp()) return;
            if (message.equalsIgnoreCase("cancel")) {
                player.sendMessage(c(PREFIX + "Cancelled."));
            } else {
                final boolean ok = switch (request.field()) {
                    case NAME -> setName(request.donateId(), message);
                    case DESCRIPTION -> setDescription(request.donateId(), message);
                    case LINK -> setLink(message);
                };
                player.sendMessage(c(ok ? PREFIX + "Saved." : "&cFailed: the link must look like https://..."));
            }
            openAdminPanel(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
    }

}
