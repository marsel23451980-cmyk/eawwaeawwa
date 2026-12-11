package me.pafias.pffa.settings;

import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Player settings: the settings book (hotbar), the 27-slot settings menu, the per-player values and what the
 * values do (ping under nametags, private messages, personal day/night, kill message visibility).
 * Definitions live in settings.yml and are edited in-game with /settingsadmin.
 */
public class SettingsManager implements Listener {

    public static final int MENU_SIZE = 27;
    private static final long DAY_TICKS = 6000L;
    private static final long NIGHT_TICKS = 18000L;

    private static final Set<String> MSG_COMMANDS = Set.of(
            "msg", "tell", "w", "whisper", "m", "t", "pm", "dm", "message", "emsg", "etell", "ewhisper");
    private static final Set<String> REPLY_COMMANDS = Set.of("r", "reply", "er", "ereply");

    private final pFFA plugin;
    private final File file;
    private final File dataDir;
    private final NamespacedKey bookKey;
    private final NamespacedKey compassKey;
    private final NamespacedKey swordKey;

    private final Map<String, SettingDef> defs = new LinkedHashMap<>();
    private final Map<UUID, Map<String, String>> data = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> lastMessaged = new ConcurrentHashMap<>();
    private final PingDisplay ping = new PingDisplay();
    /** Admin defaults of the hotbar slots (1-9, 0 = hidden) for the battle pass totem and the feather. The book uses book.slot. */
    private final Map<HotbarItem, Integer> defaultSlots = new EnumMap<>(HotbarItem.class);
    private final SettingsGui gui;

    // menu + book look (settings.yml)
    private String menuTitle = "&8Settings";
    private String fillerMaterial = "WHITE_STAINED_GLASS_PANE";
    private boolean bookEnabled = true;
    private int bookSlot = 9;
    private String bookMaterial = "ENCHANTED_BOOK";
    private String bookName = "&d&lSettings &7(Right click)";
    private List<String> bookLore = new ArrayList<>(List.of("", "&7Right click to open your settings."));
    // cosmetics compass (settings.yml)
    private String compassMaterial = "COMPASS";
    private String compassName = "&b&lCosmetics &7(Right click)";
    private List<String> compassLore = new ArrayList<>(List.of("", "&7Trims, tags, kill animations and chat color."));
    // FFA menu sword (settings.yml)
    private String swordMaterial = "DIAMOND_SWORD";
    private String swordName = "&a&lFFA Menu &7(Click)";
    private List<String> swordLore = new ArrayList<>(List.of("", "&7Click to choose an arena and join the FFA."));

    public SettingsManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "settings.yml");
        this.dataDir = new File(plugin.getDataFolder(), "playersettings");
        this.bookKey = new NamespacedKey(plugin, "settings_book");
        this.compassKey = new NamespacedKey(plugin, "cosmetics_compass");
        this.swordKey = new NamespacedKey(plugin, "ffa_menu_sword");
        if (!dataDir.exists()) dataDir.mkdirs();
        if (!file.exists()) plugin.saveResource("settings.yml", false);
        load();

        this.gui = new SettingsGui(plugin, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(gui, plugin);

        Tasks.runRepeatingSync(20L, 20L, ping::updateAll);
        // the lobby items (sword, compass, book, totem) are in the hotbar while a player is within the lobby item
        // radius (lobby.items_radius, 100 blocks) and gone as soon as he is farther away (= on an arena)
        Tasks.runRepeatingSync(20L, 5L, () -> {
            for (final Player p : Bukkit.getOnlinePlayers())
                syncLobbyItems(p);
        });

        // /ffa reload: players are already online
        for (final Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasMetadata("NPC")) continue;
            loadPlayer(p);
            applyAll(p);
            syncLobbyItems(p);
        }
    }

    public SettingsGui getGui() {
        return gui;
    }

    // ------------------------------------------------------------------ config

    public void load() {
        defs.clear();
        final YamlConfiguration yml = YamlConfiguration.loadConfiguration(file);
        menuTitle = yml.getString("menu.title", menuTitle);
        fillerMaterial = yml.getString("menu.filler", fillerMaterial);
        bookEnabled = yml.getBoolean("book.enabled", true);
        bookSlot = Math.max(1, Math.min(9, yml.getInt("book.slot", 9)));
        bookMaterial = yml.getString("book.material", bookMaterial);
        bookName = yml.getString("book.name", bookName);
        if (yml.contains("book.lore")) bookLore = new ArrayList<>(yml.getStringList("book.lore"));

        compassMaterial = yml.getString("compass.material", compassMaterial);
        compassName = yml.getString("compass.name", compassName);
        if (yml.contains("compass.lore")) compassLore = new ArrayList<>(yml.getStringList("compass.lore"));

        swordMaterial = yml.getString("sword.material", swordMaterial);
        swordName = yml.getString("sword.name", swordName);
        if (yml.contains("sword.lore")) swordLore = new ArrayList<>(yml.getStringList("sword.lore"));

        defaultSlots.clear();
        defaultSlots.put(HotbarItem.SWORD, clampSlot(yml.getInt("hotbar.sword.slot", HotbarItem.SWORD.getDefaultSlot())));
        defaultSlots.put(HotbarItem.COSMETICS, clampSlot(yml.getInt("hotbar.cosmetics.slot", HotbarItem.COSMETICS.getDefaultSlot())));
        defaultSlots.put(HotbarItem.BATTLEPASS, clampSlot(yml.getInt("hotbar.battlepass.slot", HotbarItem.BATTLEPASS.getDefaultSlot())));
        defaultSlots.put(HotbarItem.FEATHER, clampSlot(yml.getInt("hotbar.feather.slot", HotbarItem.FEATHER.getDefaultSlot())));
        // older settings.yml (no sword yet) had the feather in slot 1 - the sword owns slot 1 now, the feather goes to 3
        if (!yml.contains("hotbar.sword.slot") && defaultSlots.get(HotbarItem.FEATHER) == 1)
            defaultSlots.put(HotbarItem.FEATHER, HotbarItem.FEATHER.getDefaultSlot());

        final ConfigurationSection section = yml.getConfigurationSection("settings");
        if (section != null)
            parseSettings(section);
    }

    private static int clampSlot(int slot) {
        return Math.max(0, Math.min(9, slot));
    }

    /** Adds a built-in setting that an older settings.yml does not have yet. */
    private void ensureBuiltIn(SettingType type, String id, int wantedSlot, String name, String material, List<String> lore) {
        if (byType(type) != null) return;
        final SettingDef def = new SettingDef(id, type, name);
        def.setSlot(bySlot(wantedSlot) == null ? wantedSlot : Math.max(1, firstFreeSlot()));
        def.setMaterial(material);
        def.getLore().addAll(lore);
        for (final SettingOption o : type.defaultOptions()) def.getOptions().add(o.copy());
        def.setDefaultOption(type.defaultOptionId());
        defs.put(id, def);
        save();
    }

    private void parseSettings(ConfigurationSection section) {
        for (final String id : section.getKeys(false)) {
            final ConfigurationSection s = section.getConfigurationSection(id);
            if (s == null) continue;
            final SettingType type = SettingType.parse(s.getString("type"));
            if (type == SettingType.HOTBAR) continue; // the hotbar layout is admin-only now (/settingsadmin)
            if ("RESPAWN_ITEMS".equalsIgnoreCase(s.getString("type", "").trim())) continue; // removed setting (old settings.yml)
            final SettingDef def = new SettingDef(id, type, s.getString("name", id));
            def.setEnabled(s.getBoolean("enabled", true));
            def.setSlot(Math.max(1, Math.min(MENU_SIZE, s.getInt("slot", 1))));
            def.setPermission(s.getString("permission", ""));
            def.setMaterial(s.getString("material", "PAPER"));
            def.getLore().addAll(s.getStringList("lore"));
            for (final Map<?, ?> map : s.getMapList("options")) {
                final Object rawId = map.get("id");
                if (rawId == null) continue;
                final Object display = map.get("display");
                final Object material = map.get("material");
                final SettingOption option = new SettingOption(String.valueOf(rawId),
                        display == null ? String.valueOf(rawId) : String.valueOf(display),
                        material == null ? "" : String.valueOf(material));
                final Object commands = map.get("commands");
                if (commands instanceof List<?> list)
                    for (final Object c : list) option.getCommands().add(String.valueOf(c));
                def.getOptions().add(option);
            }
            if (def.getOptions().isEmpty())
                for (final SettingOption o : type.defaultOptions()) def.getOptions().add(o.copy());
            final String def0 = s.getString("default");
            def.setDefaultOption(def0 != null ? def0 : type.defaultOptionId());
            defs.put(id.toLowerCase(Locale.ROOT), def);
        }
    }

    public void save() {
        final YamlConfiguration yml = new YamlConfiguration();
        yml.set("menu.title", menuTitle);
        yml.set("menu.filler", fillerMaterial);
        yml.set("book.enabled", bookEnabled);
        yml.set("book.slot", bookSlot);
        yml.set("book.material", bookMaterial);
        yml.set("book.name", bookName);
        yml.set("book.lore", bookLore);
        yml.set("compass.material", compassMaterial);
        yml.set("compass.name", compassName);
        yml.set("compass.lore", compassLore);
        yml.set("sword.material", swordMaterial);
        yml.set("sword.name", swordName);
        yml.set("sword.lore", swordLore);
        yml.set("hotbar.sword.slot", defaultSlots.getOrDefault(HotbarItem.SWORD, HotbarItem.SWORD.getDefaultSlot()));
        yml.set("hotbar.cosmetics.slot", defaultSlots.getOrDefault(HotbarItem.COSMETICS, HotbarItem.COSMETICS.getDefaultSlot()));
        yml.set("hotbar.battlepass.slot", defaultSlots.getOrDefault(HotbarItem.BATTLEPASS, HotbarItem.BATTLEPASS.getDefaultSlot()));
        yml.set("hotbar.feather.slot", defaultSlots.getOrDefault(HotbarItem.FEATHER, HotbarItem.FEATHER.getDefaultSlot()));
        for (final SettingDef def : defs.values()) {
            final String path = "settings." + def.getId();
            yml.set(path + ".type", def.getType().name());
            yml.set(path + ".enabled", def.isEnabled());
            yml.set(path + ".slot", def.getSlot());
            yml.set(path + ".permission", def.getPermission());
            yml.set(path + ".material", def.getMaterial());
            yml.set(path + ".name", def.getName());
            yml.set(path + ".lore", def.getLore());
            yml.set(path + ".default", def.getDefaultOption());
            final List<Map<String, Object>> options = new ArrayList<>();
            for (final SettingOption o : def.getOptions()) {
                final Map<String, Object> map = new LinkedHashMap<>();
                map.put("id", o.getId());
                map.put("display", o.getDisplay());
                map.put("material", o.getMaterial());
                map.put("commands", new ArrayList<>(o.getCommands()));
                options.add(map);
            }
            yml.set(path + ".options", options);
        }
        try {
            yml.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save settings.yml: " + ex.getMessage());
        }
    }

    // ------------------------------------------------------------------ definitions

    public Collection<SettingDef> getDefs() {
        return defs.values();
    }

    public SettingDef getDef(String id) {
        return id == null ? null : defs.get(id.toLowerCase(Locale.ROOT));
    }

    public SettingDef byType(SettingType type) {
        for (final SettingDef def : defs.values())
            if (def.getType() == type) return def;
        return null;
    }

    public SettingDef bySlot(int slot) {
        for (final SettingDef def : defs.values())
            if (def.getSlot() == slot) return def;
        return null;
    }

    public void addDef(SettingDef def) {
        defs.put(def.getId().toLowerCase(Locale.ROOT), def);
    }

    public void removeDef(SettingDef def) {
        defs.remove(def.getId().toLowerCase(Locale.ROOT));
    }

    /** First free menu slot (1-27), or -1 if the menu is full. */
    public int firstFreeSlot() {
        for (int i = 1; i <= MENU_SIZE; i++)
            if (bySlot(i) == null) return i;
        return -1;
    }

    /** Moves a setting to a slot; a setting that is already there swaps places with it. */
    public void moveSlot(SettingDef def, int newSlot) {
        if (newSlot < 1 || newSlot > MENU_SIZE) return;
        final SettingDef other = bySlot(newSlot);
        if (other != null && other != def) other.setSlot(def.getSlot());
        def.setSlot(newSlot);
    }

    public String getMenuTitle() {
        return menuTitle;
    }

    public String getFillerMaterial() {
        return fillerMaterial;
    }

    // ------------------------------------------------------------------ book config

    public boolean isBookEnabled() {
        return bookEnabled;
    }

    public void setBookEnabled(boolean bookEnabled) {
        this.bookEnabled = bookEnabled;
    }

    public int getBookSlot() {
        return bookSlot;
    }

    public void setBookSlot(int slot) {
        this.bookSlot = Math.max(1, Math.min(9, slot));
    }

    public String getBookMaterial() {
        return bookMaterial;
    }

    public void setBookMaterial(String material) {
        this.bookMaterial = material;
    }

    public String getBookName() {
        return bookName;
    }

    public void setBookName(String name) {
        this.bookName = name;
    }

    public ItemStack createBook() {
        final ItemStack item = new ItemStack(material(bookMaterial, Material.ENCHANTED_BOOK));
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(bookName));
        meta.lore(CC.af(bookLore));
        meta.setEnchantmentGlintOverride(true);
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(bookKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isBook(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(bookKey, PersistentDataType.BYTE);
    }

    /** Puts the settings book in its hotbar slot (not for creative/spectator players). */
    public void giveBook(Player player) {
        if (!bookEnabled) return;
        final GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return;
        final int slot = getHotbarSlot(player, HotbarItem.BOOK);
        if (slot < 1) return;
        player.getInventory().setItem(slot - 1, createBook());
    }

    // ------------------------------------------------------------------ hotbar layout

    /** Admin default slot (1-9, 0 = hidden). */
    public int getDefaultHotbarSlot(HotbarItem item) {
        if (item == HotbarItem.BOOK)
            return bookEnabled ? bookSlot : 0;
        return defaultSlots.getOrDefault(item, item.getDefaultSlot());
    }

    public void setDefaultHotbarSlot(HotbarItem item, int slot) {
        if (item == HotbarItem.BOOK) {
            bookEnabled = slot > 0;
            if (slot > 0) bookSlot = clampSlot(slot);
        } else {
            defaultSlots.put(item, clampSlot(slot));
        }
    }

    /** The hotbar slot (1-9) of an item, 0 = hidden. Only admins can change it (/settingsadmin -> Hotbar defaults). */
    public int getHotbarSlot(Player player, HotbarItem item) {
        return getDefaultHotbarSlot(item);
    }

    /** Saves the player's own slot for an item (0 = hide) and moves the item in his inventory. */
    public void setHotbarSlot(Player player, HotbarItem item, int slot) {
        final Map<String, String> values = data.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>());
        values.put(item.dataKey(), slot <= 0 ? "off" : String.valueOf(Math.min(9, slot)));
    }

    /** Forgets the player's own layout (back to the admin defaults). */
    public void resetHotbar(Player player) {
        final Map<String, String> values = data.get(player.getUniqueId());
        if (values == null) return;
        for (final HotbarItem item : HotbarItem.values())
            values.remove(item.dataKey());
    }

    public void resetDefaultHotbar() {
        for (final HotbarItem item : HotbarItem.values())
            setDefaultHotbarSlot(item, item.getDefaultSlot());
    }

    /** Persists the player's layout and moves the items he has to their new slots. */
    public void commitHotbar(Player player) {
        savePlayer(player.getUniqueId(), true);
        relocate(player);
    }

    /** Moves the book / battle pass totem / feather the player already has to their slots (and removes hidden ones). */
    public void relocate(Player player) {
        final GameMode mode = player.getGameMode();
        if (mode == GameMode.CREATIVE || mode == GameMode.SPECTATOR) return;
        final PlayerInventory inv = player.getInventory();
        final me.pafias.pffa.listeners.BattlePassItemListener bp = plugin.getBattlePassItemListener();
        final Map<HotbarItem, ItemStack> found = new EnumMap<>(HotbarItem.class);
        for (int i = 0; i < 36; i++) {
            final ItemStack stack = inv.getItem(i);
            if (stack == null) continue;
            HotbarItem kind = null;
            if (isBook(stack)) kind = HotbarItem.BOOK;
            else if (bp != null && bp.isBattlePassItem(stack)) kind = HotbarItem.BATTLEPASS;
            else if (isFeather(stack)) kind = HotbarItem.FEATHER;
            else if (isCompass(stack)) kind = HotbarItem.COSMETICS;
            else if (isSword(stack)) kind = HotbarItem.SWORD;
            if (kind == null) continue;
            found.put(kind, stack);
            inv.setItem(i, null);
        }
        for (final Map.Entry<HotbarItem, ItemStack> e : found.entrySet()) {
            final int slot = getHotbarSlot(player, e.getKey());
            if (slot >= 1) inv.setItem(slot - 1, e.getValue());
        }
        syncLobbyItems(player);
    }

    // ------------------------------------------------------------------ FFA menu sword

    public ItemStack createSword() {
        final ItemStack item = new ItemStack(material(swordMaterial, Material.DIAMOND_SWORD));
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(swordName));
        meta.lore(CC.af(swordLore));
        meta.setUnbreakable(true);
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(swordKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isSword(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(swordKey, PersistentDataType.BYTE);
    }

    /** Opens the "Spawn selector" (the arenas) for the player, using his last kit (or the default one). */
    public void openArenaMenu(Player player) {
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user == null) return;
        if (user.isInDuel()) {
            player.sendMessage(CC.t("&cYou cannot do that during a duel."));
            return;
        }
        me.pafias.pffa.objects.Kit kit = user.getLastKit();
        if (kit == null || (kit.hasPermission() && !player.hasPermission(kit.getPermission())))
            kit = plugin.getSM().getKitManager().getDefaultKit();
        if (kit == null || (kit.hasPermission() && !player.hasPermission(kit.getPermission()))) {
            player.sendMessage(CC.t("&cNo kit is available for you right now."));
            return;
        }
        plugin.getSM().getGuiManager().openSpawnGui(user, kit);
    }

    // ------------------------------------------------------------------ cosmetics compass

    public ItemStack createCompass() {
        final ItemStack item = new ItemStack(material(compassMaterial, Material.COMPASS));
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(compassName));
        meta.lore(CC.af(compassLore));
        meta.addItemFlags(ItemFlag.values());
        meta.getPersistentDataContainer().set(compassKey, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isCompass(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(compassKey, PersistentDataType.BYTE);
    }

    private boolean isLobbyItem(ItemStack item) {
        return isBook(item) || isCompass(item) || isSword(item);
    }

    // ------------------------------------------------------------------ lobby items (one place decides everything)

    /** Which lobby item (book, sword, compass or feather) this stack is; null for everything else. The totem is handled by the battle pass listener. */
    private HotbarItem lobbyKind(ItemStack stack) {
        if (stack == null || stack.getType() == Material.AIR || !stack.hasItemMeta()) return null;
        final PersistentDataContainer pdc = stack.getItemMeta().getPersistentDataContainer();
        if (pdc.has(bookKey, PersistentDataType.BYTE)) return HotbarItem.BOOK;
        if (pdc.has(swordKey, PersistentDataType.BYTE)) return HotbarItem.SWORD;
        if (pdc.has(compassKey, PersistentDataType.BYTE)) return HotbarItem.COSMETICS;
        if (isFeather(stack)) return HotbarItem.FEATHER;
        return null;
    }

    private int firstFreeInventorySlot(PlayerInventory inv, int except) {
        for (int i = 9; i < 36; i++)
            if (i != except && isEmpty(inv.getItem(i))) return i;
        for (int i = 0; i < 9; i++)
            if (i != except && isEmpty(inv.getItem(i))) return i;
        return -1;
    }

    private static boolean isEmpty(ItemStack stack) {
        return stack == null || stack.getType() == Material.AIR;
    }

    /**
     * The single rule for the lobby hotbar items (settings book, FFA menu sword, cosmetics compass, battle pass
     * totem, quick respawn feather):
     * <ul>
     *   <li>within {@code lobby.items_radius} blocks (default 100) of the lobby spawn, and not on an arena, in a duel,
     *   spectating or dead: every item is in its hotbar slot, and is put back at once if anything removed it</li>
     *   <li>everywhere else (the arenas): all of them are removed</li>
     * </ul>
     * Creative players are left alone. Safe to call as often as needed (it only changes what is wrong).
     */
    public void syncLobbyItems(Player player) {
        if (player == null || !player.isOnline() || player.isDead() || player.hasMetadata("NPC")) return;
        final GameMode gm = player.getGameMode();
        if (gm == GameMode.CREATIVE) return;
        final User user = plugin.getSM().getUserManager() == null ? null : plugin.getSM().getUserManager().getUser(player);
        final boolean should = gm != GameMode.SPECTATOR && user != null
                && !user.isSpectating() && !user.isInDuel() && user.isInLobbyItemZone();

        final PlayerInventory inv = player.getInventory();
        final HotbarItem[] kinds = {HotbarItem.BOOK, HotbarItem.SWORD, HotbarItem.COSMETICS, HotbarItem.FEATHER};
        final Map<HotbarItem, Integer> target = new EnumMap<>(HotbarItem.class);
        for (final HotbarItem kind : kinds) {
            int slot = getHotbarSlot(player, kind) - 1; // 0-based, -1 = hidden
            if (kind == HotbarItem.BOOK && !bookEnabled) slot = -1;
            target.put(kind, slot >= 0 && slot <= 8 ? slot : -1);
        }

        // 1) walk through the inventory once: drop what does not belong, keep what sits in the right slot
        final Map<HotbarItem, ItemStack> moved = new EnumMap<>(HotbarItem.class);
        final Set<HotbarItem> placed = java.util.EnumSet.noneOf(HotbarItem.class);
        for (int i = 0; i < 36; i++) {
            final HotbarItem kind = lobbyKind(inv.getItem(i));
            if (kind == null) continue;
            if (should && target.get(kind) == i && !placed.contains(kind)) {
                placed.add(kind);
                continue;
            }
            if (should && target.get(kind) >= 0 && !moved.containsKey(kind))
                moved.put(kind, inv.getItem(i)); // wrong slot (hotbar layout changed): move it, don't lose it
            inv.setItem(i, null);
        }

        // 2) put back what is missing
        if (should) {
            for (final HotbarItem kind : kinds) {
                final int slot = target.get(kind);
                if (slot < 0 || placed.contains(kind)) continue;
                ItemStack item = moved.get(kind);
                if (item == null) {
                    switch (kind) {
                        case BOOK -> item = createBook();
                        case SWORD -> item = createSword();
                        case COSMETICS -> item = createCompass();
                        default -> {
                            // the feather is only given on respawn, never invented here
                        }
                    }
                }
                if (item == null) continue;
                final ItemStack occupant = inv.getItem(slot);
                if (!isEmpty(occupant)) {
                    final me.pafias.pffa.listeners.BattlePassItemListener bpl = plugin.getBattlePassItemListener();
                    if (lobbyKind(occupant) != null || (bpl != null && bpl.isBattlePassItem(occupant)))
                        continue; // two lobby items were given the same slot: leave it as it is
                    final int free = firstFreeInventorySlot(inv, slot);
                    if (free == -1) continue; // inventory is full, nothing can be moved out of the way
                    inv.setItem(free, occupant);
                }
                inv.setItem(slot, item);
            }
        }

        // 3) the battle pass totem follows the same rule (it has its own item class)
        final me.pafias.pffa.listeners.BattlePassItemListener bp = plugin.getBattlePassItemListener();
        if (bp != null) bp.update(player);
    }

    /** Kept for old callers: everything is handled by {@link #syncLobbyItems(Player)}. */
    public void updateCompass(Player player) {
        syncLobbyItems(player);
    }

    /** Kept for old callers: everything is handled by {@link #syncLobbyItems(Player)}. */
    public void updateSword(Player player) {
        syncLobbyItems(player);
    }

    // ------------------------------------------------------------------ respawn items

    /** The quick respawn feather (null when the feature is off or the player may not use it). */
    public ItemStack createFeather(Player player) {
        final ConfigurationSection config = plugin.getConfig().getConfigurationSection("death.quick_respawn");
        if (config == null || !config.getBoolean("enabled")) return null;
        final String permission = config.getString("permission");
        if (permission != null && !permission.isEmpty() && !player.hasPermission(permission)) return null;
        final Material material = Material.getMaterial(String.valueOf(config.getString("item.material")));
        if (material == null) return null;
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(config.getString("item.name")));
        meta.lore(CC.af(config.getStringList("item.lore")));
        item.setItemMeta(meta);
        return item;
    }

    public boolean isFeather(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        final ConfigurationSection config = plugin.getConfig().getConfigurationSection("death.quick_respawn");
        if (config == null) return false;
        final Material material = Material.getMaterial(String.valueOf(config.getString("item.material")));
        if (material == null || item.getType() != material) return false;
        final ItemMeta meta = item.getItemMeta();
        return meta.hasDisplayName() && meta.displayName().equals(CC.a(config.getString("item.name")));
    }

    /**
     * Gives the hotbar a player gets after dying: the feather, the settings book and (through the battle pass
     * listener) the totem, each in its own slot.
     */
    public void giveRespawnHotbar(Player player) {
        if (!player.isOnline() || player.isDead()) return;
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) return;
        final GameMode gm = player.getGameMode();
        if (gm == GameMode.CREATIVE || gm == GameMode.SPECTATOR) return;

        // the lobby items only exist near the lobby (lobby.items_radius): nothing to give on an arena
        syncLobbyItems(player);
        if (user == null || !user.isInLobbyItemZone()) return;

        final ItemStack feather = createFeather(player);
        final int slot = getHotbarSlot(player, HotbarItem.FEATHER);
        if (feather != null && slot >= 1) {
            // (a feather that is already in place is replaced by a fresh one, so there is never a duplicate)
            for (int i = 0; i < 36; i++)
                if (isFeather(player.getInventory().getItem(i))) player.getInventory().setItem(i, null);
            player.getInventory().setItem(slot - 1, feather);
            // everybody lands on the feather slot after dying: one click to get back into the fight
            player.getInventory().setHeldItemSlot(slot - 1);
        }
        giveBook(player);
        final me.pafias.pffa.listeners.BattlePassItemListener bp = plugin.getBattlePassItemListener();
        if (bp != null) bp.update(player);
    }

    /** Removes the book from a player (e.g. after the admin disabled it). */
    public void removeBook(Player player) {
        final ItemStack[] contents = player.getInventory().getContents();
        for (int i = 0; i < contents.length; i++)
            if (isBook(contents[i])) player.getInventory().setItem(i, null);
    }

    // ------------------------------------------------------------------ item building

    public static Material material(String name, Material fallback) {
        if (name == null || name.isEmpty()) return fallback;
        final Material m = Material.matchMaterial(name);
        return m == null || !m.isItem() ? fallback : m;
    }

    /** The menu item of a setting, showing the given option as the selected one. */
    public ItemStack buildItem(SettingDef def, String selectedId, boolean locked) {
        final SettingOption selected = def.getOption(selectedId);
        final String matName = selected != null && !selected.getMaterial().isEmpty() ? selected.getMaterial() : def.getMaterial();
        final ItemStack item = new ItemStack(material(matName, Material.PAPER));
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(def.getName()));
        final String value = selected == null ? selectedId : selected.getDisplay();
        final List<Component> lore = new ArrayList<>();
        for (final String line : def.getLore())
            lore.add(CC.a(line.replace("{value}", value)));
        lore.add(CC.a(""));
        if (def.getType() == SettingType.HOTBAR) {
            lore.add(CC.a(locked ? "&cYou do not have permission to change this." : "&eClick to open the panel"));
            meta.lore(lore);
            meta.addItemFlags(ItemFlag.values());
            item.setItemMeta(meta);
            return item;
        }
        for (final SettingOption o : def.getOptions()) {
            if (o == selected)
                lore.add(CC.a("&a▶ " + o.getDisplay()));
            else
                lore.add(CC.a("&8  " + ChatColor.stripColor(CC.t(o.getDisplay()))));
        }
        lore.add(CC.a(""));
        if (locked) {
            lore.add(CC.a("&cYou do not have permission to change this."));
        } else {
            lore.add(CC.a("&eLeft click: &7next option"));
            lore.add(CC.a("&eRight click: &7previous option"));
        }
        meta.lore(lore);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    // ------------------------------------------------------------------ player values

    private void loadPlayer(Player player) {
        final File f = new File(dataDir, player.getUniqueId() + ".yml");
        final Map<String, String> values = new ConcurrentHashMap<>();
        if (f.exists()) {
            final YamlConfiguration yml = YamlConfiguration.loadConfiguration(f);
            final ConfigurationSection section = yml.getConfigurationSection("values");
            if (section != null)
                for (final String key : section.getKeys(false))
                    values.put(key.toLowerCase(Locale.ROOT), section.getString(key, ""));
        }
        data.put(player.getUniqueId(), values);
    }

    private void savePlayer(UUID uuid, boolean async) {
        final Map<String, String> values = data.get(uuid);
        if (values == null) return;
        final Map<String, String> copy = new HashMap<>(values);
        final Runnable write = () -> {
            final YamlConfiguration yml = new YamlConfiguration();
            for (final Map.Entry<String, String> e : copy.entrySet())
                yml.set("values." + e.getKey(), e.getValue());
            try {
                yml.save(new File(dataDir, uuid + ".yml"));
            } catch (IOException ex) {
                plugin.getLogger().warning("Could not save settings of " + uuid + ": " + ex.getMessage());
            }
        };
        if (async) Tasks.runAsync(write);
        else write.run();
    }

    /** The option id the player has selected (the default while the setting is disabled or the value is invalid). */
    public String getValue(Player player, SettingDef def) {
        if (def == null) return null;
        if (!def.isEnabled()) return def.getDefaultOption();
        final Map<String, String> values = data.get(player.getUniqueId());
        final String stored = values == null ? null : values.get(def.getId().toLowerCase(Locale.ROOT));
        if (stored != null && def.getOption(stored) != null)
            return def.getOption(stored).getId();
        return def.getDefaultOption();
    }

    /** Value of a setting by id, for placeholders. Empty if it does not exist. */
    public String getValue(Player player, String settingId) {
        final SettingDef def = getDef(settingId);
        return def == null ? "" : getValue(player, def);
    }

    public void setValue(Player player, SettingDef def, String optionId) {
        final SettingOption option = def.getOption(optionId);
        if (option == null) return;
        data.computeIfAbsent(player.getUniqueId(), k -> new ConcurrentHashMap<>())
                .put(def.getId().toLowerCase(Locale.ROOT), option.getId());
        savePlayer(player.getUniqueId(), true);
        apply(player, def, true);
    }

    /** Selects the next (dir &gt; 0) or previous option. */
    public void cycle(Player player, SettingDef def, int dir) {
        final int size = def.getOptions().size();
        if (size == 0) return;
        final int current = Math.max(0, def.indexOf(getValue(player, def)));
        final int next = ((current + (dir >= 0 ? 1 : -1)) % size + size) % size;
        setValue(player, def, def.getOptions().get(next).getId());
    }

    // ------------------------------------------------------------------ effects

    public void applyAll(Player player) {
        for (final SettingDef def : defs.values())
            apply(player, def, false);
        if (byType(SettingType.PING) == null) ping.disable(player);
        if (byType(SettingType.TIME) == null) player.resetPlayerTime();
    }

    /** Re-applies every setting to every online player (after the admin changed something). */
    public void refreshAll() {
        for (final Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasMetadata("NPC")) continue;
            applyAll(p);
            if (!bookEnabled) removeBook(p);
            relocate(p);
        }
        gui.refreshOpenMenus();
    }

    private void apply(Player player, SettingDef def, boolean runCommands) {
        final String value = getValue(player, def);
        switch (def.getType()) {
            case PING -> {
                if (SettingType.PING_SHOWN.equals(value)) ping.enable(player);
                else ping.disable(player);
            }
            case TIME -> {
                if (SettingType.TIME_DAY.equals(value)) player.setPlayerTime(DAY_TICKS, false);
                else if (SettingType.TIME_NIGHT.equals(value)) player.setPlayerTime(NIGHT_TICKS, false);
                else player.resetPlayerTime();
            }
            default -> {
            }
        }
        if (runCommands && def.isEnabled()) {
            final SettingOption option = def.getOption(value);
            if (option != null)
                for (final String command : option.getCommands())
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command.replace("{player}", player.getName()));
        }
    }

    public void shutdown() {
        for (final UUID uuid : data.keySet())
            savePlayer(uuid, false);
        ping.disableAll();
        for (final Player p : Bukkit.getOnlinePlayers()) {
            p.resetPlayerTime();
            if (p.getOpenInventory().getTopInventory().getHolder() instanceof SettingsGui.Holder)
                p.closeInventory();
        }
        data.clear();
        lastMessaged.clear();
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        loadPlayer(player);
        // a tick later: the join listener of the plugin clears the inventory first
        Tasks.runLaterSync(2L, () -> {
            if (!player.isOnline()) return;
            applyAll(player);
            syncLobbyItems(player);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        final Player player = event.getPlayer();
        ping.forget(player);
        savePlayer(player.getUniqueId(), true);
        data.remove(player.getUniqueId());
        lastMessaged.remove(player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        final Player player = event.getPlayer();
        // the hotbar itself is given by giveRespawnHotbar (called from the DeathListener)
        Tasks.runLaterSync(3L, () -> {
            if (player.isOnline()) applyAll(player);
        });
    }

    /** A teleport ejects the ping text that rides on the player: remove it first and put it back a moment later. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onTeleport(PlayerTeleportEvent event) {
        final Player player = event.getPlayer();
        ping.detach(player);
        Tasks.runLaterSync(2L, () -> {
            if (player.isOnline()) ping.update(player);
        });
        // every teleport (arena menu, NPC, /spawn, other plugins): re-check where the lobby items belong
        Tasks.runLaterSync(1L, () -> syncLobbyItems(player));
    }

    /** A player was sent to an arena: from now on he is not "in the lobby" and the lobby items are taken away at once. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onArenaEntered(me.pafias.pffa.events.FFAPlayerSpawnedEvent event) {
        if (event.getSpawn() == null) return; // nobody was teleported
        final Player player = event.getPlayer();
        final User user = plugin.getSM().getUserManager() == null ? null : plugin.getSM().getUserManager().getUser(player);
        if (user != null) user.setInArena(true);
        syncLobbyItems(player);
        Tasks.runLaterSync(2L, () -> syncLobbyItems(player));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        final Player player = event.getPlayer();
        Tasks.runLaterSync(1L, () -> {
            if (player.isOnline()) {
                applyAll(player);
                syncLobbyItems(player);
            }
        });
    }

    // --- book

    @EventHandler(priority = EventPriority.HIGH)
    public void onBookUse(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        final boolean book = isBook(event.getItem());
        final boolean sword = isSword(event.getItem());
        if (!book && !sword && !isCompass(event.getItem())) return;
        event.setCancelled(true);
        final Player player = event.getPlayer();
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) return;
        if (sword) openArenaMenu(player); // left or right click
        else if (book) gui.openPlayerMenu(player);
        else gui.openCosmeticMenu(player);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBookDrop(PlayerDropItemEvent event) {
        if (isLobbyItem(event.getItemDrop().getItemStack()) && event.getPlayer().getGameMode() != GameMode.CREATIVE)
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBookSwap(PlayerSwapHandItemsEvent event) {
        if (isLobbyItem(event.getMainHandItem()) || isLobbyItem(event.getOffHandItem()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBookClick(InventoryClickEvent event) {
        if (event.getWhoClicked().getGameMode() == GameMode.CREATIVE) return;
        boolean book = isLobbyItem(event.getCurrentItem()) || isLobbyItem(event.getCursor());
        if (!book && event.getHotbarButton() >= 0)
            book = isLobbyItem(event.getWhoClicked().getInventory().getItem(event.getHotbarButton()));
        if (book) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onBookDrag(InventoryDragEvent event) {
        if (event.getWhoClicked().getGameMode() == GameMode.CREATIVE) return;
        if (isLobbyItem(event.getOldCursor())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeathDrops(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isLobbyItem);
    }

    // --- private messages

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        final SettingDef def = byType(SettingType.PRIVATE_MESSAGES);
        if (def == null || !def.isEnabled()) return;
        final String message = event.getMessage().trim();
        if (!message.startsWith("/")) return;
        final String[] parts = message.substring(1).split("\\s+");
        String label = parts[0].toLowerCase(Locale.ROOT);
        final int colon = label.indexOf(':');
        if (colon >= 0) label = label.substring(colon + 1);

        final Player sender = event.getPlayer();
        Player target;
        if (MSG_COMMANDS.contains(label)) {
            if (parts.length < 2) return;
            target = Bukkit.getPlayer(parts[1]);
        } else if (REPLY_COMMANDS.contains(label)) {
            final UUID last = lastMessaged.get(sender.getUniqueId());
            target = last == null ? null : Bukkit.getPlayer(last);
        } else {
            return;
        }
        if (target == null || target.equals(sender)) return;
        if (!sender.hasPermission("ffa.settings.msg.bypass")
                && SettingType.PM_BLOCKED.equals(getValue(target, def))) {
            event.setCancelled(true);
            sender.sendMessage(CC.t("&c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + " has disabled private messages."));
            return;
        }
        lastMessaged.put(sender.getUniqueId(), target.getUniqueId());
    }

    /**
     * Whether {@code target} has private messages turned off for {@code sender}. Used by /disguise, which handles
     * /msg and /r itself (its event is cancelled before {@link #onCommand} would see it).
     */
    public boolean isPrivateMessageBlocked(Player sender, Player target) {
        final SettingDef def = byType(SettingType.PRIVATE_MESSAGES);
        if (def == null || !def.isEnabled() || target == null || target.equals(sender)) return false;
        if (sender.hasPermission("ffa.settings.msg.bypass")) return false;
        return SettingType.PM_BLOCKED.equals(getValue(target, def));
    }

    /** Remembers the /r partner (same bookkeeping as for a normal /msg). */
    public void noteMessaged(Player sender, Player target) {
        lastMessaged.put(sender.getUniqueId(), target.getUniqueId());
    }

    // --- kill messages

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKillMessage(PlayerDeathEvent event) {
        final SettingDef def = byType(SettingType.KILL_MESSAGES);
        if (def == null || !def.isEnabled()) return;
        final Component message = event.deathMessage();
        if (message == null) return;
        boolean anyHidden = false;
        for (final Player p : Bukkit.getOnlinePlayers()) {
            if (!SettingType.KILL_ALL.equals(getValue(p, def))) {
                anyHidden = true;
                break;
            }
        }
        if (!anyHidden) return; // everybody sees everything: leave the vanilla broadcast alone
        final Player victim = event.getEntity();
        final Player killer = victim.getKiller();
        event.deathMessage(null); // we send it ourselves, only to the players who want it
        Bukkit.getConsoleSender().sendMessage(message);
        for (final Player p : Bukkit.getOnlinePlayers()) {
            final String value = getValue(p, def);
            final boolean show;
            if (SettingType.KILL_NONE.equals(value))
                show = false;
            else if (SettingType.KILL_SELF.equals(value))
                show = p.equals(victim) || (killer != null && p.equals(killer));
            else
                show = true;
            if (show) p.sendMessage(message);
        }
    }
}
