package me.pafias.pffa.guilds;

import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Guilds (clans) for the FFA server.
 * <ul>
 *     <li>Data is stored in {@code guilds.yml} (kills/deaths are flushed periodically and on shutdown).</li>
 *     <li>Prefixes chat messages with the guild tag, handles guild chat. There is no friendly-fire protection: guildmates can hit each other.</li>
 *     <li>Kills/deaths made inside /ft10 duels never reach this manager (duels are ignored by the death listener).</li>
 * </ul>
 */
public class GuildManager implements Listener {

    public record Invite(String guildId, UUID inviter, long expiresAt) {
    }

    private final pFFA plugin;
    private final File file;

    private final Map<String, Guild> guilds = new ConcurrentHashMap<>();
    private final Map<UUID, String> playerGuild = new ConcurrentHashMap<>();
    private final Map<UUID, List<Invite>> invites = new ConcurrentHashMap<>();
    private final Set<UUID> guildChat = ConcurrentHashMap.newKeySet();

    private volatile boolean dirty = false;
    private BukkitTask saveTask;

    public GuildManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "guilds.yml");
        load();
        plugin.getServer().getPluginManager().registerEvents(this, plugin);

        final long interval = Math.max(10, cfg().getInt("guilds.save_interval_seconds", 120)) * 20L;
        saveTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> {
            if (dirty) saveNow();
        }, interval, interval);
    }

    // ------------------------------------------------------------------ helpers

    private FileConfiguration cfg() {
        return plugin.getConfig();
    }

    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text);
    }

    public static String normalizeName(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /**
     * Accepts "b", "&amp;b" or "aqua"; returns the colour char or null if it is not one of the 16 colours.
     */
    @Nullable
    public static String parseColor(String input) {
        if (input == null) return null;
        String in = input.toLowerCase(Locale.ROOT).replace("&", "").replace("-", "_").replace(" ", "_");
        if (in.isEmpty()) return null;
        ChatColor found = null;
        if (in.length() == 1) {
            found = ChatColor.getByChar(in.charAt(0));
        } else {
            try {
                found = ChatColor.valueOf(in.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
                // not a colour name
            }
        }
        if (found == null || !found.isColor()) return null;
        return String.valueOf(found.getChar());
    }

    public static List<String> colorNames() {
        final List<String> list = new ArrayList<>();
        for (ChatColor c : ChatColor.values())
            if (c.isColor())
                list.add(c.name().toLowerCase(Locale.ROOT));
        return list;
    }

    /**
     * The guild tag as shown in chat / placeholders, e.g. "&amp;8[&amp;bABC&amp;8]" (already coloured).
     */
    public String formatTag(Guild guild) {
        final String format = cfg().getString("guilds.tag_format", "&8[{color}{tag}&8]&r");
        return color(format.replace("{color}", "&" + guild.getColor()).replace("{tag}", guild.getTag()));
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        guilds.clear();
        playerGuild.clear();
        if (!file.exists()) return;
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        final ConfigurationSection root = config.getConfigurationSection("guilds");
        if (root == null) return;
        for (String key : root.getKeys(false)) {
            final ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            try {
                final Guild guild = new Guild(
                        s.getString("name", key),
                        s.getString("tag", key),
                        s.getString("color", cfg().getString("guilds.default_color", "b")),
                        s.getLong("created", System.currentTimeMillis()));
                guild.setDescription(s.getString("description", ""));
                guild.setKills(s.getInt("kills", 0));
                guild.setDeaths(s.getInt("deaths", 0));
                final ConfigurationSection members = s.getConfigurationSection("members");
                if (members != null) {
                    for (String uuidKey : members.getKeys(false)) {
                        final UUID uuid;
                        try {
                            uuid = UUID.fromString(uuidKey);
                        } catch (IllegalArgumentException ex) {
                            continue;
                        }
                        guild.getMembers().put(uuid, GuildRole.parse(members.getString(uuidKey)));
                        final String name = s.getString("names." + uuidKey);
                        if (name != null) guild.getNames().put(uuid, name);
                        playerGuild.put(uuid, guild.getId());
                    }
                }
                if (guild.getMembers().isEmpty()) {
                    continue; // empty guilds are dropped
                }
                if (guild.getLeader() == null) {
                    // Should never happen; promote the first member so the guild is still manageable
                    guild.getMembers().put(guild.getMembers().keySet().iterator().next(), GuildRole.LEADER);
                }
                guilds.put(guild.getId(), guild);
            } catch (Exception ex) {
                plugin.getLogger().warning("Failed to load guild '" + key + "' from guilds.yml");
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            }
        }
    }

    public synchronized void saveNow() {
        dirty = false;
        final YamlConfiguration config = new YamlConfiguration();
        for (Guild guild : guilds.values()) {
            final String path = "guilds." + guild.getId();
            config.set(path + ".name", guild.getName());
            config.set(path + ".tag", guild.getTag());
            config.set(path + ".color", guild.getColor());
            config.set(path + ".description", guild.getDescription());
            config.set(path + ".created", guild.getCreatedAt());
            config.set(path + ".kills", guild.getKills());
            config.set(path + ".deaths", guild.getDeaths());
            for (Map.Entry<UUID, GuildRole> entry : guild.getMembers().entrySet()) {
                config.set(path + ".members." + entry.getKey(), entry.getValue().name());
                final String name = guild.getNames().get(entry.getKey());
                if (name != null) config.set(path + ".names." + entry.getKey(), name);
            }
        }
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save guilds.yml");
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void markDirty() {
        dirty = true;
    }

    public void shutdown() {
        if (saveTask != null) saveTask.cancel();
        saveNow();
    }

    // ------------------------------------------------------------------ lookups

    public List<Guild> getGuilds() {
        return new ArrayList<>(guilds.values());
    }

    @Nullable
    public Guild getGuildById(String id) {
        return id == null ? null : guilds.get(normalizeName(id));
    }

    /**
     * Finds a guild by name or by tag (case-insensitive).
     */
    @Nullable
    public Guild getGuild(String nameOrTag) {
        if (nameOrTag == null) return null;
        final Guild byName = guilds.get(normalizeName(nameOrTag));
        if (byName != null) return byName;
        for (Guild guild : guilds.values())
            if (guild.getTag().equalsIgnoreCase(nameOrTag))
                return guild;
        return null;
    }

    @Nullable
    public Guild getGuildOf(UUID uuid) {
        final String id = playerGuild.get(uuid);
        return id == null ? null : guilds.get(id);
    }

    @Nullable
    public Guild getGuildOf(Player player) {
        return getGuildOf(player.getUniqueId());
    }

    public boolean areGuildmates(UUID a, UUID b) {
        final String ga = playerGuild.get(a);
        return ga != null && ga.equals(playerGuild.get(b));
    }

    public List<Guild> getTop() {
        final List<Guild> list = getGuilds();
        list.sort(Comparator.comparingInt(Guild::getKills).reversed().thenComparing(Guild::getName));
        return list;
    }

    // ------------------------------------------------------------------ validation (null = ok, otherwise an error message)

    @Nullable
    public String validateName(String name) {
        final int min = cfg().getInt("guilds.name_min_length", 3);
        final int max = cfg().getInt("guilds.name_max_length", 16);
        if (!name.matches("[A-Za-z0-9_]+"))
            return "The guild name may only contain letters, numbers and '_'.";
        if (name.length() < min || name.length() > max)
            return "The guild name must be " + min + "-" + max + " characters long.";
        for (String blocked : cfg().getStringList("guilds.blocked_names"))
            if (name.toLowerCase(Locale.ROOT).contains(blocked.toLowerCase(Locale.ROOT)))
                return "This guild name is not allowed.";
        if (guilds.containsKey(normalizeName(name)))
            return "A guild with this name already exists.";
        return null;
    }

    @Nullable
    public String validateTag(String tag) {
        final int min = cfg().getInt("guilds.tag_min_length", 2);
        final int max = cfg().getInt("guilds.tag_max_length", 5);
        if (!tag.matches("[A-Za-z0-9]+"))
            return "The guild tag may only contain letters and numbers.";
        if (tag.length() < min || tag.length() > max)
            return "The guild tag must be " + min + "-" + max + " characters long.";
        for (String blocked : cfg().getStringList("guilds.blocked_names"))
            if (tag.toLowerCase(Locale.ROOT).contains(blocked.toLowerCase(Locale.ROOT)))
                return "This guild tag is not allowed.";
        for (Guild guild : guilds.values())
            if (guild.getTag().equalsIgnoreCase(tag))
                return "A guild with this tag already exists.";
        return null;
    }

    public int getMaxMembers() {
        return Math.max(1, cfg().getInt("guilds.max_members", 15));
    }

    // ------------------------------------------------------------------ mutations

    public Guild createGuild(Player leader, String name, String tag) {
        String defaultColor = parseColor(cfg().getString("guilds.default_color", "b"));
        if (defaultColor == null) defaultColor = "b";
        final Guild guild = new Guild(name, tag, defaultColor, System.currentTimeMillis());
        guild.getMembers().put(leader.getUniqueId(), GuildRole.LEADER);
        guild.getNames().put(leader.getUniqueId(), leader.getName());
        guilds.put(guild.getId(), guild);
        playerGuild.put(leader.getUniqueId(), guild.getId());
        invites.remove(leader.getUniqueId());
        saveNow();
        return guild;
    }

    public void addMember(Guild guild, Player player) {
        guild.getMembers().put(player.getUniqueId(), GuildRole.MEMBER);
        guild.getNames().put(player.getUniqueId(), player.getName());
        playerGuild.put(player.getUniqueId(), guild.getId());
        invites.remove(player.getUniqueId());
        saveNow();
    }

    public void removeMember(Guild guild, UUID uuid) {
        guild.getMembers().remove(uuid);
        guild.getNames().remove(uuid);
        playerGuild.remove(uuid);
        guildChat.remove(uuid);
        saveNow();
    }

    public void setRole(Guild guild, UUID uuid, GuildRole role) {
        if (!guild.isMember(uuid)) return;
        guild.getMembers().put(uuid, role);
        saveNow();
    }

    public void deleteGuild(Guild guild) {
        for (UUID uuid : guild.getMembers().keySet()) {
            playerGuild.remove(uuid);
            guildChat.remove(uuid);
        }
        guilds.remove(guild.getId());
        for (List<Invite> list : invites.values())
            list.removeIf(invite -> invite.guildId().equals(guild.getId()));
        saveNow();
    }

    public void broadcast(Guild guild, String message) {
        final String text = color("&6[Guilds] &f" + message);
        for (UUID uuid : guild.getMembers().keySet()) {
            final Player player = Bukkit.getPlayer(uuid);
            if (player != null) player.sendMessage(text);
        }
    }

    // ------------------------------------------------------------------ invites

    public void addInvite(UUID target, Guild guild, UUID inviter) {
        final long timeout = Math.max(5, cfg().getInt("guilds.invite_timeout_seconds", 60)) * 1000L;
        final List<Invite> list = invites.computeIfAbsent(target, ignored -> new CopyOnWriteArrayList<>());
        list.removeIf(invite -> invite.guildId().equals(guild.getId()));
        list.add(new Invite(guild.getId(), inviter, System.currentTimeMillis() + timeout));
    }

    public List<Invite> getInvites(UUID target) {
        final List<Invite> list = invites.get(target);
        if (list == null) return new ArrayList<>();
        final long now = System.currentTimeMillis();
        list.removeIf(invite -> invite.expiresAt() < now || !guilds.containsKey(invite.guildId()));
        return new ArrayList<>(list);
    }

    public boolean hasInvite(UUID target, Guild guild) {
        for (Invite invite : getInvites(target))
            if (invite.guildId().equals(guild.getId()))
                return true;
        return false;
    }

    public void removeInvite(UUID target, String guildId) {
        final List<Invite> list = invites.get(target);
        if (list != null) list.removeIf(invite -> invite.guildId().equals(guildId));
    }

    public void clearInvites(UUID target) {
        invites.remove(target);
    }

    // ------------------------------------------------------------------ guild chat

    public boolean isGuildChat(UUID uuid) {
        return guildChat.contains(uuid);
    }

    public boolean toggleGuildChat(UUID uuid) {
        if (guildChat.remove(uuid)) return false;
        guildChat.add(uuid);
        return true;
    }

    public void sendGuildChat(Player sender, Guild guild, String message) {
        final String format = cfg().getString("guilds.chat_format", "&2[Guild] &a{player}&7: &f{message}");
        final String text = color(format
                .replace("{guild}", guild.getName())
                .replace("{tag}", guild.getTag())
                .replace("{player}", me.pafias.pffa.disguise.DisguiseManager.nameOf(sender)))
                .replace("{message}", message);
        for (UUID uuid : guild.getMembers().keySet()) {
            final Player player = Bukkit.getPlayer(uuid);
            if (player != null) player.sendMessage(text);
        }
        // Players with the spy permission see every guild chat message
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (guild.isMember(online.getUniqueId())) continue;
            if (online.hasPermission("ffa.guilds.spy"))
                online.sendMessage(color("&8[Spy:" + guild.getTag() + "] ") + text);
        }
        plugin.getLogger().info("[GuildChat:" + guild.getName() + "] " + sender.getName() + ": " + message);
    }

    // ------------------------------------------------------------------ stats

    /**
     * Called for every death outside duels.
     *
     * @param killer the killer, or null when there was none
     */
    public void recordDeath(@Nullable UUID killer, UUID victim) {
        final Guild victimGuild = getGuildOf(victim);
        final Guild killerGuild = killer == null ? null : getGuildOf(killer);
        if (killerGuild != null && killerGuild == victimGuild)
            return; // killing a guildmate never counts
        if (victimGuild != null) victimGuild.setDeaths(victimGuild.getDeaths() + 1);
        if (killerGuild != null) killerGuild.setKills(killerGuild.getKills() + 1);
        if (victimGuild != null || killerGuild != null) markDirty();
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        final Guild guild = getGuildOf(player);
        if (guild == null) return;
        // Keep the stored name up to date (name changes)
        if (!player.getName().equals(guild.getNames().get(player.getUniqueId()))) {
            guild.getNames().put(player.getUniqueId(), player.getName());
            markDirty();
        }
        if (cfg().getBoolean("guilds.notify_join_quit", true))
            broadcastExcept(guild, player, "&a" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fis now online.");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        final Player player = event.getPlayer();
        guildChat.remove(player.getUniqueId());
        invites.remove(player.getUniqueId());
        final Guild guild = getGuildOf(player);
        if (guild != null && cfg().getBoolean("guilds.notify_join_quit", true))
            broadcastExcept(guild, player, "&c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fis now offline.");
    }

    private void broadcastExcept(Guild guild, Player except, String message) {
        final String text = color("&6[Guilds] &f" + message);
        for (UUID uuid : guild.getMembers().keySet()) {
            if (uuid.equals(except.getUniqueId())) continue;
            final Player player = Bukkit.getPlayer(uuid);
            if (player != null) player.sendMessage(text);
        }
    }

    /**
     * Guild chat mode + guild tag in front of the normal chat format.
     * Runs after the tags prefix (LOW) so the order is: [GUILD] tag name: message.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        final Player player = event.getPlayer();
        final Guild guild = getGuildOf(player);
        if (guild == null) {
            guildChat.remove(player.getUniqueId());
            return;
        }
        // Disguised players get no guild tag in the public chat
        final boolean disguised = plugin.getSM().getDisguiseManager() != null && plugin.getSM().getDisguiseManager().isDisguised(player);
        final User user = plugin.getSM().getUserManager().getUser(player);
        final boolean inDuel = user != null && user.isInDuel();

        if (!inDuel && guildChat.contains(player.getUniqueId())) {
            event.setCancelled(true);
            sendGuildChat(player, guild, event.getMessage());
            return;
        }
        if (!disguised && cfg().getBoolean("guilds.chat_prefix", false))
            event.setFormat(formatTag(guild).replace("%", "%%") + " " + event.getFormat());
    }

}
