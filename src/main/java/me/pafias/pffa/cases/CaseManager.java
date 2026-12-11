package me.pafias.pffa.cases;

import me.pafias.pffa.animations.AnimationManager;
import me.pafias.pffa.animations.KillAnimation;
import me.pafias.pffa.chatcolor.ChatColorManager;
import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Cosmetic cases.
 * <ul>
 *     <li>A case holds trims, tags, chat colours and kill animations, each with a weight (= chance).</li>
 *     <li>Admins create and edit cases in game ({@code /cases admin}, {@code /cases edit <id>}); stored in {@code cases.yml}.</li>
 *     <li>Players own a number of each case ({@code /cases give|take}); stored in {@code case_balances.yml}.
 *     Opening one uses it up and gives the reward through the normal managers
 *     ({@link CosmeticsManager}, {@link ChatColorManager}, {@link AnimationManager}), so it shows up in
 *     /trims, /tags, /chatcolor and /animations like anything else that was given.</li>
 * </ul>
 */
public class CaseManager implements Listener {

    public static final String PREFIX = "&6[Cases] &f";
    public static final String ADMIN_PERMISSION = "ffa.cases.admin";
    /** Most cases of one kind a player can hold. */
    public static final int MAX_BALANCE = 1_000_000;

    private static final LegacyComponentSerializer SERIALIZER =
            LegacyComponentSerializer.builder().character('&').hexColors().build();

    /** How a reward looks in menus. */
    public record Shown(Material icon, String name, String typeLabel, String detail) {
    }

    /** Either an item, or the reason why nothing could be rolled. */
    public record RollResult(@Nullable CaseItem item, @Nullable String error) {
    }

    private record Prompt(Consumer<String> handler, Runnable onCancel) {
    }

    private final pFFA plugin;
    private final File casesFile;
    private final File balancesFile;
    private final File chestsFile;
    /** Registered case chests: "world;x;y;z" to the id of the case that chest opens ("" = not linked to a case). */
    private final Map<String, String> chests = new LinkedHashMap<>();
    private final Map<String, CaseDefinition> cases = new LinkedHashMap<>();
    private final Map<UUID, Map<String, Integer>> balances = new ConcurrentHashMap<>();
    private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();
    private final CaseGui gui;
    private final CaseChestListener chestListener;

    public CaseManager(pFFA plugin) {
        this.plugin = plugin;
        this.casesFile = new File(plugin.getDataFolder(), "cases.yml");
        this.balancesFile = new File(plugin.getDataFolder(), "case_balances.yml");
        this.chestsFile = new File(plugin.getDataFolder(), "case_chests.yml");
        load();
        this.gui = new CaseGui(plugin, this);
        this.chestListener = new CaseChestListener(plugin, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getPluginManager().registerEvents(gui, plugin);
        plugin.getServer().getPluginManager().registerEvents(chestListener, plugin);
    }

    public CaseGui gui() {
        return gui;
    }

    // ------------------------------------------------------------------ text helpers

    /** &amp;-codes (and &amp;#RRGGBB) to a component, never italic (so item names look normal). */
    public static Component text(String text) {
        return SERIALIZER.deserialize(text).decoration(TextDecoration.ITALIC, false);
    }

    public void send(CommandSender to, String message) {
        to.sendMessage(text(PREFIX + message));
    }

    public static String percent(double value) {
        return String.format(Locale.ROOT, "%.2f%%", value);
    }

    public int defaultWeight() {
        return Math.max(1, plugin.getConfig().getInt("cases.default_weight", 10));
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        cases.clear();
        balances.clear();
        chests.clear();
        if (chestsFile != null && chestsFile.exists()) {
            // "world;x;y;z;case" (a 4-part entry from an older version has no case yet)
            for (String entry : YamlConfiguration.loadConfiguration(chestsFile).getStringList("chests")) {
                final String[] parts = entry.split(";");
                if (parts.length == 5)
                    chests.put(parts[0] + ";" + parts[1] + ";" + parts[2] + ";" + parts[3], parts[4].toLowerCase(Locale.ROOT));
                else if (parts.length == 4)
                    chests.put(entry, "");
            }
        }

        if (casesFile.exists()) {
            final YamlConfiguration config = YamlConfiguration.loadConfiguration(casesFile);
            final ConfigurationSection section = config.getConfigurationSection("cases");
            if (section != null) {
                for (String rawId : section.getKeys(false)) {
                    final ConfigurationSection s = section.getConfigurationSection(rawId);
                    if (s == null) continue;
                    final String id = rawId.toLowerCase(Locale.ROOT);
                    final CaseDefinition def = new CaseDefinition(id, s.getString("display", "&6" + id));
                    final Material icon = Material.matchMaterial(s.getString("icon", "CHEST"));
                    def.setIcon(icon != null && icon.isItem() && !icon.isAir() ? icon : Material.CHEST);
                    def.setDescription(s.getString("description", ""));
                    def.setAvoidDuplicates(s.getBoolean("avoid_duplicates", true));
                    for (Map<?, ?> raw : s.getMapList("items")) {
                        try {
                            final CaseItem.Type type = CaseItem.Type.valueOf(String.valueOf(raw.get("type")).toUpperCase(Locale.ROOT));
                            final String value = String.valueOf(raw.get("value"));
                            final Object w = raw.get("weight");
                            final int weight = w instanceof Number n ? n.intValue() : defaultWeight();
                            def.items().add(new CaseItem(type, value, weight));
                        } catch (IllegalArgumentException ex) {
                            plugin.getLogger().warning("cases.yml: skipped an invalid item in case '" + id + "': " + raw);
                        }
                    }
                    cases.put(id, def);
                }
            }
        }

        if (balancesFile.exists()) {
            final YamlConfiguration config = YamlConfiguration.loadConfiguration(balancesFile);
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
                    final Map<String, Integer> owned = new ConcurrentHashMap<>();
                    for (String caseId : s.getKeys(false)) {
                        final int amount = s.getInt(caseId);
                        if (amount > 0) owned.put(caseId.toLowerCase(Locale.ROOT), amount);
                    }
                    if (!owned.isEmpty()) balances.put(uuid, owned);
                }
            }
        }
    }

    /** Re-reads both files (/cases reload). */
    public void reload() {
        load();
    }

    public synchronized void saveCases() {
        final YamlConfiguration config = new YamlConfiguration();
        for (CaseDefinition def : cases.values()) {
            final String path = "cases." + def.id();
            config.set(path + ".display", def.display());
            config.set(path + ".icon", def.icon().name());
            config.set(path + ".description", def.description());
            config.set(path + ".avoid_duplicates", def.avoidDuplicates());
            final List<Map<String, Object>> items = new ArrayList<>();
            for (CaseItem item : def.items()) {
                final Map<String, Object> map = new LinkedHashMap<>();
                map.put("type", item.type().name());
                map.put("value", item.value());
                map.put("weight", item.weight());
                items.add(map);
            }
            config.set(path + ".items", items);
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(casesFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save cases.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public synchronized void saveBalances() {
        final YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, Map<String, Integer>> entry : balances.entrySet()) {
            for (Map.Entry<String, Integer> owned : entry.getValue().entrySet()) {
                if (owned.getValue() > 0)
                    config.set("players." + entry.getKey() + "." + owned.getKey(), owned.getValue());
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(balancesFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save case_balances.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public synchronized void saveChests() {
        final YamlConfiguration config = new YamlConfiguration();
        final List<String> lines = new ArrayList<>();
        for (Map.Entry<String, String> entry : chests.entrySet())
            lines.add(entry.getKey() + ";" + entry.getValue());
        config.set("chests", lines);
        try {
            plugin.getDataFolder().mkdirs();
            config.save(chestsFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save case_chests.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void shutdown() {
        chestListener.shutdown();
        gui.shutdown();
        prompts.clear();
        saveCases();
        saveBalances();
        saveChests();
    }

    // ------------------------------------------------------------------ case chests (Ender Chests that open the cases)

    private static String chestKey(Block block) {
        return block.getWorld().getName() + ";" + block.getX() + ";" + block.getY() + ";" + block.getZ();
    }

    /** @return the location of a stored chest key, or null if its world is not loaded */
    @Nullable
    public static Location parseChestKey(String key) {
        final String[] parts = key.split(";");
        if (parts.length != 4) return null;
        final org.bukkit.World world = Bukkit.getWorld(parts[0]);
        if (world == null) return null;
        try {
            return new Location(world, Integer.parseInt(parts[1]), Integer.parseInt(parts[2]), Integer.parseInt(parts[3]));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public boolean isCaseChest(Block block) {
        return chests.containsKey(chestKey(block));
    }

    /** @return the case this chest opens, or null if the chest is not linked to an existing case */
    @Nullable
    public CaseDefinition getChestCase(Block block) {
        final String id = chests.get(chestKey(block));
        return id == null || id.isEmpty() ? null : getCase(id);
    }

    /** Makes the Ender Chest open the given case. @return false if it already was a case chest (it is linked to the new case anyway) */
    public boolean setChest(Block block, String caseId) {
        final String key = chestKey(block);
        final boolean created = !chests.containsKey(key);
        chests.put(key, caseId.toLowerCase(Locale.ROOT));
        saveChests();
        chestListener.refreshHolograms();
        return created;
    }

    /** @return false if it was not a case chest */
    public boolean removeChest(Block block) {
        if (chests.remove(chestKey(block)) == null) return false;
        saveChests();
        chestListener.refreshHolograms();
        return true;
    }

    public List<String> getChestKeys() {
        return new ArrayList<>(chests.keySet());
    }

    /** Chest key ("world;x;y;z") to case id ("" = not linked). */
    public Map<String, String> getChests() {
        return new LinkedHashMap<>(chests);
    }

    /**
     * Opening from /cases: operators always, everybody else only when {@code cases.allow_command_open} is true.
     * By default cases are opened at the Ender Chest.
     */
    public boolean canOpenByCommand(Player player) {
        return player.hasPermission(ADMIN_PERMISSION) || plugin.getConfig().getBoolean("cases.allow_command_open", false);
    }

    // ------------------------------------------------------------------ cases

    public Collection<CaseDefinition> getCases() {
        return Collections.unmodifiableCollection(cases.values());
    }

    @Nullable
    public CaseDefinition getCase(@Nullable String id) {
        return id == null ? null : cases.get(id.toLowerCase(Locale.ROOT));
    }

    /** @return the new case, or null if the id is invalid or taken */
    @Nullable
    public CaseDefinition createCase(String id, String display) {
        id = id.toLowerCase(Locale.ROOT);
        if (!CosmeticsManager.isValidId(id) || cases.containsKey(id)) return null;
        final CaseDefinition def = new CaseDefinition(id, display);
        cases.put(id, def);
        saveCases();
        return def;
    }

    /** Deletes the case and every copy of it that players hold. */
    public boolean deleteCase(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (cases.remove(id) == null) return false;
        for (Map<String, Integer> owned : balances.values())
            owned.remove(id);
        balances.values().removeIf(Map::isEmpty);
        final String deletedId = id;
        chests.replaceAll((key, caseId) -> caseId.equals(deletedId) ? "" : caseId);
        saveCases();
        saveBalances();
        saveChests();
        chestListener.refreshHolograms();
        return true;
    }

    // ------------------------------------------------------------------ balances (/cases give | take)

    public int getBalance(UUID uuid, String caseId) {
        final Map<String, Integer> owned = balances.get(uuid);
        return owned == null ? 0 : owned.getOrDefault(caseId.toLowerCase(Locale.ROOT), 0);
    }

    /** The cases a player holds (only existing ones, in the order they were created). */
    public Map<String, Integer> getBalances(UUID uuid) {
        final Map<String, Integer> result = new LinkedHashMap<>();
        final Map<String, Integer> owned = balances.get(uuid);
        if (owned == null) return result;
        for (CaseDefinition def : cases.values()) {
            final int amount = owned.getOrDefault(def.id(), 0);
            if (amount > 0) result.put(def.id(), amount);
        }
        return result;
    }

    /** @return false if the case does not exist or the amount is not positive */
    public boolean give(UUID uuid, String caseId, int amount) {
        final CaseDefinition def = getCase(caseId);
        if (def == null || amount <= 0) return false;
        balances.computeIfAbsent(uuid, ignored -> new ConcurrentHashMap<>())
                .merge(def.id(), amount, (a, b) -> (int) Math.min(MAX_BALANCE, (long) a + b));
        saveBalances();
        return true;
    }

    /** Takes up to {@code amount} (never goes below 0). @return how many were really taken */
    public int take(UUID uuid, String caseId, int amount) {
        final CaseDefinition def = getCase(caseId);
        if (def == null || amount <= 0) return 0;
        final Map<String, Integer> owned = balances.get(uuid);
        if (owned == null) return 0;
        final int have = owned.getOrDefault(def.id(), 0);
        final int taken = Math.min(have, amount);
        if (taken <= 0) return 0;
        if (have - taken <= 0) owned.remove(def.id());
        else owned.put(def.id(), have - taken);
        if (owned.isEmpty()) balances.remove(uuid);
        saveBalances();
        return taken;
    }

    // ------------------------------------------------------------------ rewards

    private CosmeticsManager cosmetics() {
        return plugin.getSM().getCosmeticsManager();
    }

    private ChatColorManager chat() {
        return plugin.getSM().getChatColorManager();
    }

    private AnimationManager animations() {
        return plugin.getSM().getAnimationManager();
    }

    /** True while the thing the item points to still exists (a deleted tag or a disabled animation is not valid). */
    public boolean isValid(CaseItem item) {
        final CosmeticsManager cosmetics = cosmetics();
        final ChatColorManager chat = chat();
        final AnimationManager animations = animations();
        return switch (item.type()) {
            case TRIM -> cosmetics != null && cosmetics.trimNames().contains(item.value());
            case TAG -> cosmetics != null && cosmetics.getTag(item.value()) != null;
            case CHATCOLOR -> chat != null && chat.giveNames().contains(item.value());
            case ANIMATION -> animations != null && animations.get(item.value()) != null;
        };
    }

    public List<CaseItem> validItems(CaseDefinition def) {
        final List<CaseItem> list = new ArrayList<>();
        for (CaseItem item : def.items())
            if (isValid(item)) list.add(item);
        return list;
    }

    /** Everything that can be added to a case for this type, as values for {@link CaseItem}. */
    public List<String> availableValues(CaseItem.Type type) {
        final List<String> values = new ArrayList<>();
        switch (type) {
            case TRIM -> {
                if (cosmetics() != null) values.addAll(cosmetics().trimNames());
            }
            case TAG -> {
                if (cosmetics() != null)
                    for (CosmeticsManager.Tag tag : cosmetics().getTags()) values.add(tag.id());
            }
            case CHATCOLOR -> {
                if (chat() != null) values.addAll(chat().giveNames());
            }
            case ANIMATION -> {
                if (animations() != null)
                    for (KillAnimation animation : animations().available()) values.add(animation.id());
            }
        }
        return values;
    }

    public boolean owns(UUID uuid, CaseItem item) {
        return switch (item.type()) {
            case TRIM -> cosmetics() != null && cosmetics().ownsTrim(uuid, item.value());
            case TAG -> cosmetics() != null && cosmetics().ownsTag(uuid, item.value());
            case CHATCOLOR -> chat() != null && chat().owns(uuid, item.value());
            case ANIMATION -> animations() != null && animations().owns(uuid, item.value());
        };
    }

    /** Gives the reward with the normal managers. @return false if it does not exist any more */
    public boolean award(UUID uuid, CaseItem item) {
        return switch (item.type()) {
            case TRIM -> cosmetics() != null && cosmetics().grantTrim(uuid, item.value());
            case TAG -> cosmetics() != null && cosmetics().grant(uuid, item.value());
            case CHATCOLOR -> chat() != null && chat().grant(uuid, item.value());
            case ANIMATION -> animations() != null && animations().grant(uuid, item.value());
        };
    }

    /** Where the player can use the reward. */
    public static String usageHint(CaseItem.Type type) {
        return switch (type) {
            case TRIM -> "Choose the material with /trims.";
            case TAG -> "Equip it with /tags.";
            case CHATCOLOR -> "Use it with /chatcolor.";
            case ANIMATION -> "Select it with /animations.";
        };
    }

    public Shown describe(CaseItem item) {
        final String label = item.type().label();
        switch (item.type()) {
            case TRIM -> {
                return new Shown(CosmeticsManager.patternIcon(item.value()),
                        "&b" + CosmeticsManager.prettify(item.value()) + " &7Trim", label,
                        "The pattern; you choose the material in /trims.");
            }
            case TAG -> {
                final CosmeticsManager cosmetics = cosmetics();
                final CosmeticsManager.Tag tag = cosmetics == null ? null : cosmetics.getTag(item.value());
                if (tag == null)
                    return new Shown(Material.BARRIER, "&c" + item.value() + " &7(tag deleted)", label, "");
                return new Shown(Material.NAME_TAG, tag.display(), label, tag.description() == null ? "" : tag.description());
            }
            case CHATCOLOR -> {
                if (item.value().equals("hex"))
                    return new Shown(Material.NETHER_STAR, "&dCustom hex colours", label, "Unlocks any #RRGGBB chat colour.");
                if (item.value().equals("format"))
                    return new Shown(Material.FEATHER, "&eBold &7/ &oItalic &r&echat", label, "Unlocks bold and italic chat messages.");
                final ChatColorManager.ColorEntry entry = ChatColorManager.findColor(item.value());
                if (entry == null)
                    return new Shown(Material.BARRIER, "&c" + item.value() + " &7(unknown colour)", label, "");
                return new Shown(entry.icon(), "&" + entry.code() + CosmeticsManager.prettify(entry.name()) + " &7chat colour", label, "");
            }
            case ANIMATION -> {
                final AnimationManager animations = animations();
                final KillAnimation animation = animations == null ? null : animations.get(item.value());
                if (animation == null)
                    return new Shown(Material.BARRIER, "&c" + item.value() + " &7(animation missing)", label, "");
                return new Shown(animation.icon(), animation.displayName(), label, AnimationManager.plain(animation.description()));
            }
        }
        return new Shown(Material.BARRIER, item.value(), label, "");
    }

    // ------------------------------------------------------------------ rolling

    /** Chance (0-100) of an item among everything that can drop right now. */
    public double chance(CaseDefinition def, CaseItem item) {
        long total = 0;
        for (CaseItem other : validItems(def)) total += other.weight();
        return total == 0 ? 0 : item.weight() * 100.0 / total;
    }

    /** Weighted random pick. The pool must not be empty. */
    public CaseItem pick(List<CaseItem> pool) {
        long total = 0;
        for (CaseItem item : pool) total += item.weight();
        long roll = ThreadLocalRandom.current().nextLong(total);
        for (CaseItem item : pool) {
            roll -= item.weight();
            if (roll < 0) return item;
        }
        return pool.get(pool.size() - 1);
    }

    /** Decides what a player would get; nothing is given or used up here. */
    public RollResult roll(CaseDefinition def, UUID uuid) {
        final List<CaseItem> valid = validItems(def);
        if (valid.isEmpty())
            return new RollResult(null, "This case is empty (or everything in it is unavailable).");
        // Duplicates can drop: the pool is everything in the case, so a case never "runs out"
        final List<CaseItem> pool = valid;
        return new RollResult(pick(pool), null);
    }

    // ------------------------------------------------------------------ chat input (rename, weight, ...)

    /**
     * Closes the menu and waits for the player's next chat message ("cancel" aborts it).
     * Both callbacks run on the main thread.
     */
    public void prompt(Player player, String message, Consumer<String> handler, Runnable onCancel) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new Prompt(handler, onCancel));
        send(player, message);
        send(player, "&7Type &ccancel &7to abort.");
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        final Prompt prompt = prompts.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        final Player player = event.getPlayer();
        final String message = event.getMessage().trim();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (message.equalsIgnoreCase("cancel")) {
                send(player, "&cCancelled.");
                prompt.onCancel().run();
            } else {
                prompt.handler().accept(message);
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        prompts.remove(event.getPlayer().getUniqueId());
    }

}
