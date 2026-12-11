package me.pafias.pffa.portals;

import me.pafias.pffa.combatlog.CombatLogManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.settings.SettingsManager;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Portals: an NPC (any NPC created with {@code /ffa npc create <name> ...}) whose name equals the name of a portal
 * teleports whoever clicks it to the stored destination - also into another world, and also back again.
 * <p>
 * The destination is stored as plain world name + coordinates (not as a Bukkit Location object), so a world that is
 * loaded later than pFFA (Multiverse, ...) can never break the file. The world is looked up when somebody uses the portal.
 */
public class PortalManager {

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_\\-]{1,32}");

    private final pFFA plugin;
    private final File file;
    private YamlConfiguration config;

    private final Map<String, Portal> portals = new ConcurrentHashMap<>();
    private final Map<UUID, Long> cooldowns = new ConcurrentHashMap<>();

    private long cooldownMs = 1500L;
    private boolean clearInventory = true;
    private GameMode gameMode = GameMode.ADVENTURE; // null = do not touch
    private String message = "&aTeleporting to &f%name%&a...";

    public PortalManager(pFFA plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "portals.yml");
        reload();
    }

    public static final class Portal {
        private final String name;
        private final String world;
        private final double x, y, z;
        private final float yaw, pitch;
        private final String permission;

        Portal(String name, String world, double x, double y, double z, float yaw, float pitch, String permission) {
            this.name = name;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.permission = permission == null ? "" : permission;
        }

        public String getName() {
            return name;
        }

        public String getWorldName() {
            return world;
        }

        public String getPermission() {
            return permission;
        }

        public String describe() {
            return world + " " + Math.round(x * 10) / 10.0 + " " + Math.round(y * 10) / 10.0 + " " + Math.round(z * 10) / 10.0;
        }

        /** @return the destination, or null when its world is not loaded */
        public Location toLocation() {
            final World w = Bukkit.getWorld(world);
            return w == null ? null : new Location(w, x, y, z, yaw, pitch);
        }
    }

    // ------------------------------------------------------------------ storage

    public final synchronized void reload() {
        portals.clear();
        if (!file.exists()) {
            try {
                plugin.getDataFolder().mkdirs();
                file.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not create portals.yml", e);
            }
        }
        config = YamlConfiguration.loadConfiguration(file);

        cooldownMs = Math.max(0L, config.getLong("settings.cooldown_ms", 1500L));
        clearInventory = config.getBoolean("settings.clear_inventory", true);
        message = config.getString("settings.message", message);
        final String gm = config.getString("settings.gamemode", "ADVENTURE");
        gameMode = null;
        if (gm != null && !gm.equalsIgnoreCase("NONE")) {
            try {
                gameMode = GameMode.valueOf(gm.toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                gameMode = GameMode.ADVENTURE;
                plugin.getLogger().warning("portals.yml: unknown gamemode '" + gm + "', using ADVENTURE");
            }
        }
        // write the defaults so that the admin can see and edit them
        config.addDefault("settings.cooldown_ms", cooldownMs);
        config.addDefault("settings.clear_inventory", clearInventory);
        config.addDefault("settings.gamemode", gm == null ? "ADVENTURE" : gm);
        config.addDefault("settings.message", message);
        config.options().copyDefaults(true);

        final ConfigurationSection section = config.getConfigurationSection("portals");
        if (section != null) {
            for (final String key : section.getKeys(false)) {
                final ConfigurationSection s = section.getConfigurationSection(key);
                if (s == null || s.getString("world") == null) {
                    plugin.getLogger().warning("portals.yml: portal '" + key + "' has no world, skipped");
                    continue;
                }
                portals.put(key(key), new Portal(key, s.getString("world"), s.getDouble("x"), s.getDouble("y"), s.getDouble("z"),
                        (float) s.getDouble("yaw"), (float) s.getDouble("pitch"), s.getString("permission", "")));
            }
        }
        save();
        plugin.getLogger().info("Loaded " + portals.size() + " portal(s).");
    }

    private synchronized void save() {
        try {
            config.save(file);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save portals.yml", e);
        }
    }

    private static String key(String name) {
        return name == null ? "" : name.toLowerCase(Locale.ROOT);
    }

    // ------------------------------------------------------------------ admin API

    public boolean isPortal(String name) {
        return name != null && portals.containsKey(key(name));
    }

    public Collection<Portal> getPortals() {
        return new ArrayList<>(portals.values());
    }

    public Portal get(String name) {
        return name == null ? null : portals.get(key(name));
    }

    /**
     * Creates or replaces a portal whose destination is {@code destination}.
     *
     * @throws IllegalArgumentException if the name is invalid or already used by a kit or a spawn
     */
    public synchronized void set(String name, Location destination, String permission) {
        if (name == null || !NAME.matcher(name).matches())
            throw new IllegalArgumentException("Portal names may only contain letters, digits, _ and - (max 32).");
        if (destination == null || destination.getWorld() == null)
            throw new IllegalArgumentException("Invalid destination.");
        // NPCs are linked to their kit/spawn/portal by name, so the names must be unique
        if (plugin.getSM().getKitManager() != null && plugin.getSM().getKitManager().getKit(name) != null)
            throw new IllegalArgumentException("A kit named '" + name + "' exists. Pick another portal name.");
        if (plugin.getSM().getSpawnManager() != null && plugin.getSM().getSpawnManager().getSpawn(name) != null)
            throw new IllegalArgumentException("A spawn named '" + name + "' exists. Pick another portal name.");

        final String path = "portals." + name;
        config.set("portals." + name, null);
        config.set(path + ".world", destination.getWorld().getName());
        config.set(path + ".x", destination.getX());
        config.set(path + ".y", destination.getY());
        config.set(path + ".z", destination.getZ());
        config.set(path + ".yaw", (double) destination.getYaw());
        config.set(path + ".pitch", (double) destination.getPitch());
        config.set(path + ".permission", permission == null ? "" : permission);
        save();
        portals.put(key(name), new Portal(name, destination.getWorld().getName(), destination.getX(), destination.getY(),
                destination.getZ(), destination.getYaw(), destination.getPitch(), permission));
    }

    public synchronized boolean remove(String name) {
        final Portal p = portals.remove(key(name));
        if (p == null) return false;
        config.set("portals." + p.getName(), null);
        save();
        return true;
    }

    // ------------------------------------------------------------------ using a portal

    /**
     * Called when a player clicks an NPC named like a portal. Always returns true for an existing portal (the click is
     * consumed), also when the player is refused.
     */
    public boolean use(Player player, String name) {
        final Portal portal = get(name);
        if (portal == null || player == null || !player.isOnline()) return false;

        // the client sends several packets for one click (and two events for the two hands)
        final long now = System.currentTimeMillis();
        final Long last = cooldowns.get(player.getUniqueId());
        if (last != null && now - last < cooldownMs) return true;
        cooldowns.put(player.getUniqueId(), now);

        final User user = plugin.getSM().getUserManager() == null ? null : plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) {
            player.sendMessage(CC.t("&cYou cannot do that during a duel."));
            return true;
        }
        if (user != null && user.isSpectating()) {
            player.sendMessage(CC.t("&cStop spectating first."));
            return true;
        }
        final CombatLogManager combat = plugin.getSM().getCombatLogManager();
        if (combat != null && combat.isInCombat(player)) {
            player.sendMessage(CC.t("&cYou cannot do that while in combat."));
            return true;
        }
        if (isInMiniGame(player)) {
            player.sendMessage(CC.t("&cLeave your game first: &f/mg leave"));
            return true;
        }
        if (!portal.getPermission().isEmpty() && !player.hasPermission(portal.getPermission())) {
            player.sendMessage(CC.t("&cYou don't have permission to use this portal."));
            return true;
        }
        final Location destination = portal.toLocation();
        if (destination == null) {
            player.sendMessage(CC.t("&cThis portal is not available right now (its world is not loaded)."));
            plugin.getLogger().warning("Portal '" + portal.getName() + "': world '" + portal.getWorldName() + "' is not loaded.");
            return true;
        }

        teleport(player, user, destination);
        if (message != null && !message.isEmpty())
            player.sendMessage(CC.t(message.replace("%name%", portal.getName())));
        return true;
    }

    /** Admin test: teleports without any checks. */
    public boolean adminTeleport(Player player, String name) {
        final Portal portal = get(name);
        if (portal == null) return false;
        final Location destination = portal.toLocation();
        if (destination == null) return false;
        player.teleport(destination);
        return true;
    }

    private void teleport(Player player, User user, Location destination) {
        final GameMode current = player.getGameMode();
        final boolean keepItems = current == GameMode.CREATIVE || current == GameMode.SPECTATOR; // admins keep everything
        if (!keepItems) {
            if (clearInventory) {
                player.setItemOnCursor(null);
                player.getInventory().clear(); // also armor and offhand
                player.getInventory().setArmorContents(new org.bukkit.inventory.ItemStack[4]);
                player.getInventory().setItemInOffHand(null);
                for (final PotionEffect effect : new ArrayList<>(player.getActivePotionEffects()))
                    player.removePotionEffect(effect.getType());
            }
            player.setHealth(player.getMaxHealth());
            player.setFoodLevel(20);
            player.setSaturation(5f);
            if (gameMode != null) player.setGameMode(gameMode);
        }
        player.setFireTicks(0);
        player.setFallDistance(0f);
        player.setVelocity(new Vector());
        if (user != null) user.setInArena(false);

        player.teleport(destination);
        player.playSound(destination, Sound.ENTITY_ENDERMAN_TELEPORT, 0.6f, 1.2f);

        // back in the lobby: hand out the lobby items again (outside of it they are removed by the SettingsManager)
        final SettingsManager settings = plugin.getSM().getSettingsManager();
        if (settings != null) {
            Tasks.runLaterSync(2L, () -> {
                if (player.isOnline()) settings.syncLobbyItems(player);
            });
            Tasks.runLaterSync(10L, () -> {
                if (player.isOnline()) settings.syncLobbyItems(player);
            });
        }
    }

    /** True when the MiniGames plugin is installed and the player is in one of its games (reflection: no hard dependency). */
    private boolean isInMiniGame(Player player) {
        try {
            final Plugin mg = Bukkit.getPluginManager().getPlugin("MiniGames");
            if (mg == null || !mg.isEnabled()) return false;
            final Object manager = mg.getClass().getMethod("manager").invoke(mg);
            if (manager == null) return false;
            return manager.getClass().getMethod("gameOf", Player.class).invoke(manager, player) != null;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public List<String> names() {
        final List<String> list = new ArrayList<>();
        for (final Portal p : portals.values()) list.add(p.getName());
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }
}
