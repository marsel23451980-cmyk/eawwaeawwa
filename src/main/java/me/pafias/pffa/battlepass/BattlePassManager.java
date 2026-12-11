package me.pafias.pffa.battlepass;

import me.pafias.pffa.animations.AnimationManager;
import me.pafias.pffa.animations.KillAnimation;
import me.pafias.pffa.chatcolor.ChatColorManager;
import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.Sound;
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
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Battle pass: /bp, /battlepass, /free.
 * <ul>
 *     <li>Two pages (tracks): FREE (everybody) and PREMIUM (permission {@value #PREMIUM_PERMISSION}).</li>
 *     <li>Every tier has a name, an XP requirement and a reward. When the player's XP (the normal pFFA XP) reaches
 *     the requirement he can click the tier to claim the reward.</li>
 *     <li>Rewards: one cosmetic (a single tag or a single armor trim), a kill animation or a chat colour (colour / hex / bold+italic).
 *     Claimed rewards are remembered per player, so changing a tier later never takes a reward away.</li>
 *     <li>/bp admin: admin panel (permission {@value #ADMIN_PERMISSION}) to edit names, XP and rewards.</li>
 * </ul>
 * Config: {@code battlepass.yml}. Player progress: {@code battlepass-players.yml}.
 * Colour codes with '&amp;' work in all names.
 */
public class BattlePassManager implements Listener {

    public static final String PREMIUM_PERMISSION = "ffa.battlepass.premium";
    public static final String ADMIN_PERMISSION = "ffa.battlepass.admin";
    /** Slots 0-44 of a 54 slot menu. */
    public static final int MAX_TIERS = 45;
    private static final String PREFIX = "&6[BattlePass] &f";
    /** Cosmetic reward value of one trim pattern: "trim:coast". Tag ids can't contain ':'. */
    public static final String TRIM_PREFIX = "trim:";
    /** Old reward that unlocked every trim at once. Not supported any more. */
    private static final String LEGACY_ALL_TRIMS = "trims";
    private static final String HEX = "hex";
    private static final String FORMAT = "format";

    // ------------------------------------------------------------------ model

    public enum Track {
        FREE("free", "&aFree"),
        PREMIUM("premium", "&6Premium");

        private final String id;
        private final String title;

        Track(String id, String title) {
            this.id = id;
            this.title = title;
        }

        public String id() {
            return id;
        }

        public String title() {
            return title;
        }

        public Track other() {
            return this == FREE ? PREMIUM : FREE;
        }

        public static Track parse(String text) {
            if (text == null) return null;
            for (Track track : values()) if (track.id.equalsIgnoreCase(text)) return track;
            return null;
        }
    }

    public enum RewardType {NONE, COSMETIC, ANIMATION, CHATCOLOR}

    public record Reward(RewardType type, String value) {
        public static final Reward NONE = new Reward(RewardType.NONE, "");

        public String key() {
            return type.name().toLowerCase(Locale.ROOT) + ":" + value;
        }
    }

    public static final class Tier {
        private final String id;
        private String name;
        private int xp;
        private Reward reward;

        Tier(String id, String name, int xp, Reward reward) {
            this.id = id;
            this.name = name;
            this.xp = xp;
            this.reward = reward;
        }

        public String id() {
            return id;
        }

        public String name() {
            return name;
        }

        public int xp() {
            return xp;
        }

        public Reward reward() {
            return reward;
        }
    }

    private static final class PlayerData {
        final Set<String> claimed = ConcurrentHashMap.newKeySet();   // tier ids
        final Set<String> unlocked = ConcurrentHashMap.newKeySet();  // Reward#key()
    }

    private enum MenuType {PLAYER, ADMIN, TYPE_PICKER, VALUE_PICKER}

    private record PickEntry(String value, ItemStack item) {
    }

    private static final class MenuHolder implements InventoryHolder {
        final MenuType type;
        final Track track;
        final Map<Integer, String> slots = new HashMap<>(); // slot -> tier id or "#action"
        String tierId;
        RewardType pickType;
        int page;
        List<PickEntry> entries = List.of();
        Inventory inventory;

        MenuHolder(MenuType type, Track track) {
            this.type = type;
            this.track = track;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    private enum Field {NAME, XP, PASS_NAME}

    private record Pending(Field field, Track track, String tierId) {
    }

    private record DeleteAsk(String tierId, long time) {
    }

    // ------------------------------------------------------------------ state

    private final pFFA plugin;
    private final File file;
    private final File playersFile;
    private final Map<Track, List<Tier>> tiers = new EnumMap<>(Track.class);
    private final Map<UUID, PlayerData> players = new ConcurrentHashMap<>();
    private final Map<UUID, Pending> pending = new ConcurrentHashMap<>();
    private final Map<UUID, DeleteAsk> deleteAsk = new ConcurrentHashMap<>();
    private String passName = "&6&lBattle Pass";
    private int nextId = 1;
    /** Tiers that still had the old "all trims" reward when the config was loaded. */
    private final Set<String> legacyTrimTiers = ConcurrentHashMap.newKeySet();

    public BattlePassManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "battlepass.yml");
        this.playersFile = new File(plugin.getDataFolder(), "battlepass-players.yml");
        load();
        loadPlayers();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void shutdown() {
        save();
        savePlayers();
    }

    /** Re-reads battlepass.yml (/bp reload). Player progress is kept. */
    public void reload() {
        load();
    }

    // ------------------------------------------------------------------ helpers

    private static Component legacy(String text) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(text)
                .decoration(TextDecoration.ITALIC, false);
    }

    private static String c(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    private static ItemStack item(Material material, String name, boolean glow, String... lore) {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(legacy(name));
        final List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(line.isEmpty() ? Component.empty() : legacy(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        if (glow) meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    private static ItemStack item(Material material, String name, boolean glow, List<String> lore) {
        return item(material, name, glow, lore.toArray(new String[0]));
    }

    private static String bar(int current, int required) {
        final int total = 20;
        final int filled = required <= 0 ? total : (int) Math.min(total, (long) current * total / required);
        return "&a" + "|".repeat(filled) + "&8" + "|".repeat(total - filled);
    }

    private int xpOf(Player player) {
        final User user = plugin.getSM().getUserManager().getUser(player);
        return user == null ? 0 : user.getXp();
    }

    private PlayerData data(UUID uuid) {
        return players.computeIfAbsent(uuid, ignored -> new PlayerData());
    }

    private String newId() {
        return "t" + (nextId++);
    }

    private void sort(Track track) {
        tiers.get(track).sort(Comparator.comparingInt(Tier::xp));
    }

    private Tier findTier(Track track, String id) {
        if (id == null) return null;
        for (Tier tier : tiers.get(track)) if (tier.id.equals(id)) return tier;
        return null;
    }

    // ------------------------------------------------------------------ storage

    private void defaults() {
        addDefault(Track.FREE, "&aFirst blood", 100, RewardType.CHATCOLOR, "aqua");
        addDefault(Track.FREE, "&aWarrior", 300, RewardType.ANIMATION, "blood");
        addDefault(Track.FREE, "&aVeteran", 600, RewardType.CHATCOLOR, "gold");
        addDefault(Track.FREE, "&aChampion", 1000, RewardType.ANIMATION, "explosion");
        addDefault(Track.PREMIUM, "&6Elite", 200, RewardType.CHATCOLOR, HEX);
        addDefault(Track.PREMIUM, "&6Legend", 500, RewardType.ANIMATION, "lightning");
        addDefault(Track.PREMIUM, "&6Master", 800, RewardType.CHATCOLOR, FORMAT);
        addDefault(Track.PREMIUM, "&6Mythic", 1500, RewardType.ANIMATION, "helix");
    }

    private void addDefault(Track track, String name, int xp, RewardType type, String value) {
        tiers.get(track).add(new Tier(newId(), name, xp, new Reward(type, value)));
    }

    private static RewardType parseType(String text) {
        if (text == null) return RewardType.NONE;
        try {
            return RewardType.valueOf(text.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return RewardType.NONE;
        }
    }

    private void load() {
        tiers.clear();
        for (Track track : Track.values()) tiers.put(track, new CopyOnWriteArrayList<>());
        if (!file.exists()) {
            defaults();
            save();
            return;
        }
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        passName = config.getString("name", passName);
        nextId = Math.max(1, config.getInt("next_id", 1));
        for (Track track : Track.values()) {
            final ConfigurationSection section = config.getConfigurationSection("tracks." + track.id() + ".tiers");
            if (section == null) continue;
            for (String id : section.getKeys(false)) {
                final ConfigurationSection s = section.getConfigurationSection(id);
                if (s == null) continue;
                final RewardType type = parseType(s.getString("reward_type"));
                final String value = s.getString("reward_value", "").toLowerCase(Locale.ROOT);
                final boolean legacy = type == RewardType.COSMETIC && value.equals(LEGACY_ALL_TRIMS);
                if (legacy) legacyTrimTiers.add(id);
                final Reward reward = legacy || type == RewardType.NONE || value.isBlank() ? Reward.NONE : new Reward(type, value);
                tiers.get(track).add(new Tier(id, s.getString("name", "&fTier"), Math.max(0, s.getInt("xp", 0)), reward));
            }
            sort(track);
        }
    }

    private synchronized void save() {
        final YamlConfiguration config = new YamlConfiguration();
        config.set("name", passName);
        config.set("next_id", nextId);
        for (Track track : Track.values()) {
            for (Tier tier : tiers.get(track)) {
                final String path = "tracks." + track.id() + ".tiers." + tier.id;
                config.set(path + ".name", tier.name);
                config.set(path + ".xp", tier.xp);
                config.set(path + ".reward_type", tier.reward.type().name());
                config.set(path + ".reward_value", tier.reward.value());
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save battlepass.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    private void loadPlayers() {
        if (!playersFile.exists()) return;
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(playersFile);
        final ConfigurationSection section = config.getConfigurationSection("players");
        if (section == null) return;
        boolean migrated = false;
        for (String key : section.getKeys(false)) {
            final UUID uuid;
            try {
                uuid = UUID.fromString(key);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            final PlayerData data = new PlayerData();
            data.claimed.addAll(section.getStringList(key + ".claimed"));
            data.unlocked.addAll(section.getStringList(key + ".unlocked"));
            // take away the old "all trims" unlock and let these players claim the tier again
            if (data.unlocked.remove(new Reward(RewardType.COSMETIC, LEGACY_ALL_TRIMS).key())) {
                data.claimed.removeAll(legacyTrimTiers);
                migrated = true;
            }
            players.put(uuid, data);
        }
        if (migrated) {
            savePlayers();
            save();
        }
    }

    private synchronized void savePlayers() {
        final YamlConfiguration config = new YamlConfiguration();
        for (Map.Entry<UUID, PlayerData> entry : players.entrySet()) {
            final PlayerData data = entry.getValue();
            if (data.claimed.isEmpty() && data.unlocked.isEmpty()) continue;
            config.set("players." + entry.getKey() + ".claimed", new ArrayList<>(data.claimed));
            config.set("players." + entry.getKey() + ".unlocked", new ArrayList<>(data.unlocked));
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(playersFile);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save battlepass-players.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    // ------------------------------------------------------------------ API used by the other managers
    // (thread safe: the chat events are async)

    public boolean hasUnlocked(UUID uuid, RewardType type, String value) {
        final PlayerData data = players.get(uuid);
        return data != null && value != null
                && data.unlocked.contains(new Reward(type, value.toLowerCase(Locale.ROOT)).key());
    }

    public boolean hasAny(UUID uuid, RewardType type) {
        final PlayerData data = players.get(uuid);
        if (data == null) return false;
        final String prefix = type.name().toLowerCase(Locale.ROOT) + ":";
        for (String key : data.unlocked) if (key.startsWith(prefix)) return true;
        return false;
    }

    /** True when some tier gives this reward: such a reward is locked for everybody who did not earn it. */
    public boolean isRewardAnywhere(RewardType type, String value) {
        for (List<Tier> list : tiers.values())
            for (Tier tier : list)
                if (tier.reward.type() == type && tier.reward.value().equalsIgnoreCase(value)) return true;
        return false;
    }

    public boolean isPremium(Player player) {
        return player.hasPermission(PREMIUM_PERMISSION);
    }

    /**
     * Called when an animation is deleted for good: tiers that gave it as a reward become "reward not set".
     *
     * @return how many tiers were changed
     */
    public int removeAnimationRewards(String animationId) {
        int changed = 0;
        for (Track track : Track.values()) {
            for (Tier tier : tiers.get(track)) {
                if (tier.reward.type() == RewardType.ANIMATION && tier.reward.value().equalsIgnoreCase(animationId)) {
                    tier.reward = Reward.NONE;
                    changed++;
                }
            }
        }
        if (changed > 0) save();
        return changed;
    }

    public List<Tier> getTiers(Track track) {
        return new ArrayList<>(tiers.get(track));
    }

    // ------------------------------------------------------------------ rewards

    /** Does the thing the reward points at exist right now? */
    private boolean exists(Reward reward) {
        return switch (reward.type()) {
            case NONE -> false;
            case ANIMATION -> {
                final AnimationManager manager = plugin.getSM().getAnimationManager();
                yield manager != null && manager.get(reward.value()) != null;
            }
            case CHATCOLOR -> reward.value().equals(HEX) || reward.value().equals(FORMAT)
                    || ChatColorManager.findColor(reward.value()) != null;
            case COSMETIC -> {
                final CosmeticsManager manager = plugin.getSM().getCosmeticsManager();
                if (manager == null) yield false;
                yield reward.value().startsWith(TRIM_PREFIX)
                        ? manager.trimNames().contains(reward.value().substring(TRIM_PREFIX.length()))
                        : manager.getTag(reward.value()) != null;
            }
        };
    }

    public String describe(Reward reward) {
        return switch (reward.type()) {
            case NONE -> "&cnot set";
            case ANIMATION -> {
                final AnimationManager manager = plugin.getSM().getAnimationManager();
                final KillAnimation animation = manager == null ? null : manager.get(reward.value());
                yield "&dKill animation: &r" + (animation != null ? animation.displayName() : "&c" + reward.value() + " (missing)");
            }
            case CHATCOLOR -> {
                if (reward.value().equals(HEX)) yield "&bChat colour: &fany hex colour";
                if (reward.value().equals(FORMAT)) yield "&bChat format: &fbold / italic";
                final ChatColorManager.ColorEntry entry = ChatColorManager.findColor(reward.value());
                yield "&bChat colour: " + (entry != null ? "&" + entry.code() + entry.name() : "&c" + reward.value() + " (missing)");
            }
            case COSMETIC -> {
                if (reward.value().startsWith(TRIM_PREFIX))
                    yield "&aArmor trim: &f" + CosmeticsManager.prettify(reward.value().substring(TRIM_PREFIX.length()));
                final CosmeticsManager manager = plugin.getSM().getCosmeticsManager();
                final CosmeticsManager.Tag tag = manager == null ? null : manager.getTag(reward.value());
                yield "&aCosmetic tag: &r" + (tag != null ? tag.display() : "&c" + reward.value() + " (missing)");
            }
        };
    }

    private Material rewardIcon(Reward reward) {
        return switch (reward.type()) {
            case ANIMATION -> {
                final AnimationManager manager = plugin.getSM().getAnimationManager();
                final KillAnimation animation = manager == null ? null : manager.get(reward.value());
                yield animation != null ? animation.icon() : Material.FIREWORK_ROCKET;
            }
            case CHATCOLOR -> {
                if (reward.value().equals(HEX)) yield Material.AMETHYST_SHARD;
                if (reward.value().equals(FORMAT)) yield Material.FEATHER;
                final ChatColorManager.ColorEntry entry = ChatColorManager.findColor(reward.value());
                yield entry != null ? entry.icon() : Material.WHITE_WOOL;
            }
            case COSMETIC -> reward.value().startsWith(TRIM_PREFIX)
                    ? CosmeticsManager.patternIcon(reward.value().substring(TRIM_PREFIX.length()))
                    : Material.NAME_TAG;
            case NONE -> Material.BARRIER;
        };
    }

    // ------------------------------------------------------------------ claiming

    /** @return null on success, otherwise an error message */
    public String claim(Player player, Track track, Tier tier) {
        if (tier.reward.type() == RewardType.NONE) return "The reward of this tier is not set yet.";
        final PlayerData data = data(player.getUniqueId());
        if (data.claimed.contains(tier.id)) return "You already claimed this reward.";
        if (track == Track.PREMIUM && !isPremium(player)) return "This reward is for Premium players only.";
        final int xp = xpOf(player);
        if (xp < tier.xp) return "You need " + tier.xp + " XP for this reward (you have " + xp + ").";
        if (!exists(tier.reward)) return "This reward is not available right now. Tell an admin.";
        data.claimed.add(tier.id);
        data.unlocked.add(tier.reward.key());
        savePlayers();
        return null;
    }

    private void claimOne(Player player, Track track, Tier tier) {
        final String error = claim(player, track, tier);
        if (error != null) {
            player.sendMessage(c("&c" + error));
            return;
        }
        player.sendMessage(c(PREFIX + "Reward claimed: " + describe(tier.reward)));
        player.sendMessage(c("&7" + hint(tier.reward)));
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
    }

    private static String hint(Reward reward) {
        return switch (reward.type()) {
            case ANIMATION -> "Pick it with /animations";
            case CHATCOLOR -> "Pick it with /chatcolor";
            case COSMETIC -> reward.value().startsWith(TRIM_PREFIX) ? "Pick it with /trims" : "Equip it with /tags";
            default -> "";
        };
    }

    public void claimAll(Player player, Track track) {
        int claimed = 0;
        String lastError = null;
        for (Tier tier : tiers.get(track)) {
            if (tier.reward.type() == RewardType.NONE) continue;
            final PlayerData data = players.get(player.getUniqueId());
            if (data != null && data.claimed.contains(tier.id)) continue;
            final String error = claim(player, track, tier);
            if (error == null) {
                claimed++;
                player.sendMessage(c(PREFIX + "Reward claimed: " + describe(tier.reward)));
            } else if (!error.startsWith("You need")) {
                lastError = error;
            }
        }
        if (claimed > 0) player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        else player.sendMessage(c("&c" + (lastError != null ? lastError : "Nothing to claim right now.")));
    }

    /** Called by {@link User#addXp(int)}: tells the player when he reached a new reward. */
    public void onXpChanged(Player player, int oldXp, int newXp) {
        if (newXp <= oldXp) return;
        final PlayerData data = players.get(player.getUniqueId());
        final boolean premium = isPremium(player);
        int count = 0;
        for (Track track : Track.values()) {
            if (track == Track.PREMIUM && !premium) continue;
            for (Tier tier : tiers.get(track)) {
                if (tier.reward.type() == RewardType.NONE) continue;
                if (tier.xp > oldXp && tier.xp <= newXp && (data == null || !data.claimed.contains(tier.id))) count++;
            }
        }
        if (count == 0) return;
        player.sendMessage(c(PREFIX + (count == 1 ? "&eYou reached a new reward!" : "&eYou reached &6" + count + " &enew rewards!")
                + " &7Claim it with &f/bp"));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1f, 1f);
    }

    // ------------------------------------------------------------------ player menu

    public void openMenu(Player player, Track track) {
        final MenuHolder holder = new MenuHolder(MenuType.PLAYER, track);
        holder.inventory = Bukkit.createInventory(holder, 54, legacy(passName + " &8- " + track.title()));
        final int xp = xpOf(player);
        final boolean premium = isPremium(player);
        final PlayerData data = players.get(player.getUniqueId());
        final List<Tier> list = tiers.get(track);

        for (int i = 0; i < list.size() && i < MAX_TIERS; i++) {
            final Tier tier = list.get(i);
            final boolean claimed = data != null && data.claimed.contains(tier.id);
            holder.inventory.setItem(i, tierItem(tier, track, xp, premium, claimed));
            holder.slots.put(i, tier.id);
        }

        holder.inventory.setItem(47, item(Material.LIME_DYE, Track.FREE.title() + " &7page", track == Track.FREE,
                "&7Rewards for everybody", "", track == Track.FREE ? "&aYou are here" : "&eClick to open"));
        holder.slots.put(47, "#free");
        holder.inventory.setItem(51, item(Material.GOLD_INGOT, Track.PREMIUM.title() + " &7page", track == Track.PREMIUM,
                "&7Extra rewards for Premium players", premium ? "&aYou have Premium" : "&cYou don't have Premium (see /rank)", "",
                track == Track.PREMIUM ? "&aYou are here" : "&eClick to open"));
        holder.slots.put(51, "#premium");

        Tier next = null;
        for (Tier tier : list) {
            if (tier.xp > xp) {
                next = tier;
                break;
            }
        }
        holder.inventory.setItem(49, item(Material.EXPERIENCE_BOTTLE, "&eYour XP: &f" + xp, false,
                next == null ? "&7You reached every tier of this page!"
                        : "&7Next tier: &f" + next.xp + " XP &8(" + (next.xp - xp) + " left)",
                next == null ? "" : bar(xp, next.xp)));
        holder.inventory.setItem(53, item(Material.CHEST, "&a&lClaim everything", false,
                "&7Claim all rewards you can claim", "&7on this page", "", "&eClick"));
        holder.slots.put(53, "#claim");
        player.openInventory(holder.inventory);
    }

    private ItemStack tierItem(Tier tier, Track track, int xp, boolean premium, boolean claimed) {
        final boolean reached = xp >= tier.xp;
        final boolean locked = track == Track.PREMIUM && !premium;
        final boolean hasReward = tier.reward.type() != RewardType.NONE;
        final Material icon;
        boolean glow = false;
        final String status;
        if (claimed) {
            icon = Material.LIME_STAINED_GLASS_PANE;
            status = "&aClaimed";
        } else if (!hasReward) {
            icon = Material.GRAY_STAINED_GLASS_PANE;
            status = "&7Reward not set yet";
        } else if (locked) {
            icon = Material.PURPLE_STAINED_GLASS_PANE;
            status = reached ? "&6Premium only &7(you have enough XP)" : "&6Premium only";
        } else if (reached) {
            icon = rewardIcon(tier.reward);
            glow = true;
            status = "&e&lClick to claim!";
        } else {
            icon = Material.RED_STAINED_GLASS_PANE;
            status = "&cLocked: " + (tier.xp - xp) + " XP left";
        }
        final List<String> lore = new ArrayList<>();
        lore.add("&7Reward: " + describe(tier.reward));
        lore.add("&7Required XP: &f" + tier.xp);
        if (!claimed) lore.add(bar(Math.min(xp, tier.xp), tier.xp));
        lore.add("");
        lore.add(status);
        return item(icon, tier.name, glow, lore);
    }

    // ------------------------------------------------------------------ admin panel

    private boolean isAdmin(Player player) {
        return player.hasPermission(ADMIN_PERMISSION);
    }

    public void openAdmin(Player player, Track track) {
        if (!isAdmin(player)) {
            player.sendMessage(c("&cAdmins only."));
            return;
        }
        final MenuHolder holder = new MenuHolder(MenuType.ADMIN, track);
        holder.inventory = Bukkit.createInventory(holder, 54, legacy("&4Battle pass admin &8- " + track.title()));
        final List<Tier> list = tiers.get(track);
        for (int i = 0; i < list.size() && i < MAX_TIERS; i++) {
            final Tier tier = list.get(i);
            holder.inventory.setItem(i, item(
                    tier.reward.type() == RewardType.NONE ? Material.PAPER : rewardIcon(tier.reward), tier.name, false,
                    "&8id: " + tier.id,
                    "&7Required XP: &f" + tier.xp,
                    "&7Reward: " + describe(tier.reward),
                    "",
                    "&eLeft-click &7- change the name",
                    "&eRight-click &7- change the XP",
                    "&eShift + left-click &7- change the reward",
                    "&cShift + right-click &7- delete the tier"));
            holder.slots.put(i, tier.id);
        }
        holder.inventory.setItem(45, item(Material.OAK_SIGN, "&ePass name", false,
                "&7" + passName, "", "&eClick to change"));
        holder.slots.put(45, "#name");
        holder.inventory.setItem(47, item(Material.LIME_DYE, Track.FREE.title() + " &7tiers", track == Track.FREE,
                track == Track.FREE ? "&aEditing this page" : "&eClick to edit"));
        holder.slots.put(47, "#free");
        holder.inventory.setItem(49, item(Material.EMERALD, "&a&lAdd a tier", false,
                "&7Adds a new tier at the end of this page", "&7(max " + MAX_TIERS + " per page)", "",
                "&eClick"));
        holder.slots.put(49, "#add");
        holder.inventory.setItem(51, item(Material.GOLD_INGOT, Track.PREMIUM.title() + " &7tiers", track == Track.PREMIUM,
                track == Track.PREMIUM ? "&aEditing this page" : "&eClick to edit"));
        holder.slots.put(51, "#premium");
        holder.inventory.setItem(53, item(Material.COMPASS, "&bPlayer view", false,
                "&7Open the battle pass like a player sees it"));
        holder.slots.put(53, "#view");
        player.openInventory(holder.inventory);
    }

    private void openTypePicker(Player player, Track track, Tier tier) {
        final MenuHolder holder = new MenuHolder(MenuType.TYPE_PICKER, track);
        holder.tierId = tier.id;
        holder.inventory = Bukkit.createInventory(holder, 27, legacy("&4Reward type"));
        holder.inventory.setItem(10, item(Material.NAME_TAG, "&aCosmetic", false,
                "&7Tags / titles and armor trims", "&7(/tags, /trims)", "", "&eClick"));
        holder.slots.put(10, "#type:COSMETIC");
        holder.inventory.setItem(12, item(Material.FIREWORK_ROCKET, "&dKill animation", false,
                "&7A kill animation (/animations)", "", "&eClick"));
        holder.slots.put(12, "#type:ANIMATION");
        holder.inventory.setItem(14, item(Material.LIME_DYE, "&bChat colour", false,
                "&7A chat colour, hex colours or bold / italic", "&7(/chatcolor)", "", "&eClick"));
        holder.slots.put(14, "#type:CHATCOLOR");
        holder.inventory.setItem(16, item(Material.BARRIER, "&cNo reward", false,
                "&7The tier stays, but gives nothing", "", "&eClick"));
        holder.slots.put(16, "#type:NONE");
        holder.inventory.setItem(22, item(Material.ARROW, "&eBack", false));
        holder.slots.put(22, "#back");
        player.openInventory(holder.inventory);
    }

    private List<PickEntry> entriesFor(RewardType type) {
        final List<PickEntry> list = new ArrayList<>();
        switch (type) {
            case ANIMATION -> {
                final AnimationManager manager = plugin.getSM().getAnimationManager();
                if (manager != null)
                    for (KillAnimation animation : manager.available())
                        list.add(new PickEntry(animation.id(), item(animation.icon(), animation.displayName(), false,
                                "&7" + animation.description(),
                                animation.isBlocks() ? "&5Block animation" : animation.isSwords() ? "&bSword animation" : "&8Particle animation", "", "&eClick to choose")));
            }
            case CHATCOLOR -> {
                for (ChatColorManager.ColorEntry entry : ChatColorManager.COLORS)
                    list.add(new PickEntry(entry.name(), item(entry.icon(), "&" + entry.code() + entry.name(), false,
                            "&7Chat colour", "", "&eClick to choose")));
                list.add(new PickEntry(HEX, item(Material.AMETHYST_SHARD, "&bHex colours", false,
                        "&7Any #RRGGBB colour", "", "&eClick to choose")));
                list.add(new PickEntry(FORMAT, item(Material.FEATHER, "&bBold / italic", false,
                        "&7Bold and italic chat", "", "&eClick to choose")));
            }
            case COSMETIC -> {
                final CosmeticsManager manager = plugin.getSM().getCosmeticsManager();
                if (manager != null)
                    for (String trim : manager.trimNames())
                        list.add(new PickEntry(TRIM_PREFIX + trim, item(CosmeticsManager.patternIcon(trim),
                                "&aArmor trim: &f" + CosmeticsManager.prettify(trim), false,
                                "&7Unlocks only this trim", "", "&eClick to choose")));
                if (manager != null)
                    for (CosmeticsManager.Tag tag : manager.getTags())
                        list.add(new PickEntry(tag.id(), item(Material.NAME_TAG, tag.display(), false,
                                "&8id: " + tag.id(), "", "&eClick to choose")));
            }
            default -> {
            }
        }
        return list;
    }

    private void openValuePicker(Player player, Track track, Tier tier, RewardType type, int page) {
        final List<PickEntry> entries = entriesFor(type);
        final int pages = Math.max(1, (entries.size() + MAX_TIERS - 1) / MAX_TIERS);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final MenuHolder holder = new MenuHolder(MenuType.VALUE_PICKER, track);
        holder.tierId = tier.id;
        holder.pickType = type;
        holder.page = current;
        holder.entries = entries;
        holder.inventory = Bukkit.createInventory(holder, 54,
                legacy("&4Choose the reward" + (pages > 1 ? " &8(" + (current + 1) + "/" + pages + ")" : "")));
        for (int i = 0; i < MAX_TIERS; i++) {
            final int index = current * MAX_TIERS + i;
            if (index >= entries.size()) break;
            holder.inventory.setItem(i, entries.get(index).item());
            holder.slots.put(i, "#v:" + index);
        }
        if (entries.isEmpty())
            holder.inventory.setItem(22, item(Material.BARRIER, "&cNothing to choose from", false,
                    type == RewardType.COSMETIC ? "&7Create tags first: /tags create <id> <display>" : "&7Nothing available"));
        if (current > 0) {
            holder.inventory.setItem(45, item(Material.ARROW, "&ePrevious page", false));
            holder.slots.put(45, "#prev");
        }
        holder.inventory.setItem(49, item(Material.BARRIER, "&eBack", false, "&7Back to the reward types"));
        holder.slots.put(49, "#back");
        if (current < pages - 1) {
            holder.inventory.setItem(53, item(Material.ARROW, "&eNext page", false));
            holder.slots.put(53, "#next");
        }
        player.openInventory(holder.inventory);
    }

    private void askInput(Player player, Field field, Track track, String tierId) {
        pending.put(player.getUniqueId(), new Pending(field, track, tierId));
        player.closeInventory();
        final String what = switch (field) {
            case NAME -> "the new name of the tier";
            case XP -> "the new required XP of the tier (a whole number)";
            case PASS_NAME -> "the new name of the battle pass";
        };
        player.sendMessage(c(PREFIX + "Type in chat " + what + "&f."));
        player.sendMessage(c("&7Colour codes with the ampersand work. Type &ccancel&7 to cancel."));
    }

    private void reopenLater(Player player, Runnable open) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (player.isOnline()) open.run();
        });
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof MenuHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getInventory()) return;
        final String key = holder.slots.get(event.getSlot());
        if (key == null) return;

        switch (holder.type) {
            case PLAYER -> clickPlayer(player, holder, key);
            case ADMIN -> clickAdmin(player, holder, key, event.getClick());
            case TYPE_PICKER -> clickTypePicker(player, holder, key);
            case VALUE_PICKER -> clickValuePicker(player, holder, key);
        }
    }

    private void clickPlayer(Player player, MenuHolder holder, String key) {
        switch (key) {
            case "#free" -> reopenLater(player, () -> openMenu(player, Track.FREE));
            case "#premium" -> reopenLater(player, () -> openMenu(player, Track.PREMIUM));
            case "#claim" -> {
                claimAll(player, holder.track);
                reopenLater(player, () -> openMenu(player, holder.track));
            }
            default -> {
                final Tier tier = findTier(holder.track, key);
                if (tier == null) return;
                claimOne(player, holder.track, tier);
                reopenLater(player, () -> openMenu(player, holder.track));
            }
        }
    }

    private void clickAdmin(Player player, MenuHolder holder, String key, ClickType click) {
        if (!isAdmin(player)) {
            player.closeInventory();
            return;
        }
        final Track track = holder.track;
        switch (key) {
            case "#free" -> reopenLater(player, () -> openAdmin(player, Track.FREE));
            case "#premium" -> reopenLater(player, () -> openAdmin(player, Track.PREMIUM));
            case "#view" -> reopenLater(player, () -> openMenu(player, track));
            case "#name" -> askInput(player, Field.PASS_NAME, track, null);
            case "#add" -> {
                final List<Tier> list = tiers.get(track);
                if (list.size() >= MAX_TIERS) {
                    player.sendMessage(c("&cA page can have at most " + MAX_TIERS + " tiers."));
                    return;
                }
                final int xp = list.isEmpty() ? 100 : list.get(list.size() - 1).xp + 100;
                list.add(new Tier(newId(), "&fNew tier", xp, Reward.NONE));
                sort(track);
                save();
                reopenLater(player, () -> openAdmin(player, track));
            }
            default -> {
                final Tier tier = findTier(track, key);
                if (tier == null) return;
                if (click == ClickType.SHIFT_LEFT) {
                    reopenLater(player, () -> openTypePicker(player, track, tier));
                } else if (click == ClickType.SHIFT_RIGHT) {
                    final long now = System.currentTimeMillis();
                    final DeleteAsk ask = deleteAsk.get(player.getUniqueId());
                    if (ask != null && ask.tierId().equals(tier.id) && now - ask.time() < 5000) {
                        deleteAsk.remove(player.getUniqueId());
                        tiers.get(track).remove(tier);
                        save();
                        player.sendMessage(c(PREFIX + "Tier deleted."));
                        reopenLater(player, () -> openAdmin(player, track));
                    } else {
                        deleteAsk.put(player.getUniqueId(), new DeleteAsk(tier.id, now));
                        player.sendMessage(c("&cShift + right-click the tier again within 5 seconds to delete it."));
                    }
                } else if (click == ClickType.RIGHT) {
                    askInput(player, Field.XP, track, tier.id);
                } else {
                    askInput(player, Field.NAME, track, tier.id);
                }
            }
        }
    }

    private void clickTypePicker(Player player, MenuHolder holder, String key) {
        if (!isAdmin(player)) {
            player.closeInventory();
            return;
        }
        final Tier tier = findTier(holder.track, holder.tierId);
        if (tier == null) {
            reopenLater(player, () -> openAdmin(player, holder.track));
            return;
        }
        if (key.equals("#back")) {
            reopenLater(player, () -> openAdmin(player, holder.track));
            return;
        }
        if (!key.startsWith("#type:")) return;
        final RewardType type = parseType(key.substring("#type:".length()));
        if (type == RewardType.NONE) {
            tier.reward = Reward.NONE;
            save();
            reopenLater(player, () -> openAdmin(player, holder.track));
        } else {
            reopenLater(player, () -> openValuePicker(player, holder.track, tier, type, 0));
        }
    }

    private void clickValuePicker(Player player, MenuHolder holder, String key) {
        if (!isAdmin(player)) {
            player.closeInventory();
            return;
        }
        final Tier tier = findTier(holder.track, holder.tierId);
        if (tier == null) {
            reopenLater(player, () -> openAdmin(player, holder.track));
            return;
        }
        switch (key) {
            case "#back" -> reopenLater(player, () -> openTypePicker(player, holder.track, tier));
            case "#prev" -> reopenLater(player, () -> openValuePicker(player, holder.track, tier, holder.pickType, holder.page - 1));
            case "#next" -> reopenLater(player, () -> openValuePicker(player, holder.track, tier, holder.pickType, holder.page + 1));
            default -> {
                if (!key.startsWith("#v:")) return;
                final int index;
                try {
                    index = Integer.parseInt(key.substring(3));
                } catch (NumberFormatException ex) {
                    return;
                }
                if (index < 0 || index >= holder.entries.size()) return;
                tier.reward = new Reward(holder.pickType, holder.entries.get(index).value().toLowerCase(Locale.ROOT));
                save();
                player.sendMessage(c(PREFIX + "Reward set: " + describe(tier.reward)));
                reopenLater(player, () -> openAdmin(player, holder.track));
            }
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
            if (!player.isOnline() || !isAdmin(player)) return;
            if (message.equalsIgnoreCase("cancel")) {
                player.sendMessage(c(PREFIX + "Cancelled."));
            } else {
                final String error = apply(request, message);
                player.sendMessage(c(error == null ? PREFIX + "Saved." : "&c" + error));
            }
            openAdmin(player, request.track());
        });
    }

    /** @return null on success, otherwise an error message */
    private String apply(Pending request, String message) {
        if (message.isBlank()) return "The text can't be empty.";
        switch (request.field()) {
            case PASS_NAME -> passName = message;
            case NAME -> {
                final Tier tier = findTier(request.track(), request.tierId());
                if (tier == null) return "This tier no longer exists.";
                tier.name = message;
            }
            case XP -> {
                final Tier tier = findTier(request.track(), request.tierId());
                if (tier == null) return "This tier no longer exists.";
                final int xp;
                try {
                    xp = Integer.parseInt(message);
                } catch (NumberFormatException ex) {
                    return "Type a whole number, for example 500.";
                }
                if (xp < 0 || xp > 1_000_000_000) return "The XP must be between 0 and 1000000000.";
                tier.xp = xp;
                sort(request.track());
            }
        }
        save();
        return null;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        pending.remove(event.getPlayer().getUniqueId());
        deleteAsk.remove(event.getPlayer().getUniqueId());
    }

}
