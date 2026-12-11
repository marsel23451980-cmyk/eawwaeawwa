package me.pafias.pffa.media;

import me.pafias.pffa.pFFA;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Arena: a separate arena for media / streamers. The spawn point is stored in {@code mediaarena.yml}
 * (set in game with /ma setspawn). Players with ffa.ma can invite others with /ma invite.
 */
public class MediaArenaManager {

    public record Invite(UUID inviter, long expiresAt) {
    }

    private final pFFA plugin;
    private final String configSection;
    private final String fileName;
    private final File file;
    private Location spawn;
    private final Map<UUID, Invite> invites = new ConcurrentHashMap<>();

    /** Media arena (/ma): spawn in mediaarena.yml, settings in config section media_arena. */
    public MediaArenaManager(pFFA plugin) {
        this(plugin, "mediaarena.yml", "media_arena");
    }

    /**
     * Generic arena. Used for the media arena (/ma) and the donator arena (/ca).
     *
     * @param fileName      file in the plugin folder that stores the spawn
     * @param configSection config.yml section with the settings (invite_timeout_seconds)
     */
    public MediaArenaManager(pFFA plugin, String fileName, String configSection) {
        this.plugin = plugin;
        this.fileName = fileName;
        this.configSection = configSection;
        this.file = new File(plugin.getDataFolder(), fileName);
        load();
    }

    private void load() {
        spawn = null;
        if (!file.exists()) return;
        final YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        final World world = Bukkit.getWorld(config.getString("spawn.world", ""));
        if (world == null) return;
        spawn = new Location(world,
                config.getDouble("spawn.x"), config.getDouble("spawn.y"), config.getDouble("spawn.z"),
                (float) config.getDouble("spawn.yaw"), (float) config.getDouble("spawn.pitch"));
    }

    @Nullable
    public Location getSpawn() {
        return spawn == null ? null : spawn.clone();
    }

    public void setSpawn(Location location) {
        spawn = location.clone();
        final YamlConfiguration config = new YamlConfiguration();
        config.set("spawn.world", location.getWorld().getName());
        config.set("spawn.x", location.getX());
        config.set("spawn.y", location.getY());
        config.set("spawn.z", location.getZ());
        config.set("spawn.yaw", location.getYaw());
        config.set("spawn.pitch", location.getPitch());
        try {
            plugin.getDataFolder().mkdirs();
            config.save(file);
        } catch (IOException ex) {
            plugin.getLogger().severe("Failed to save " + fileName);
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
        }
    }

    public void addInvite(UUID target, UUID inviter) {
        final long timeout = Math.max(5, plugin.getConfig().getInt(configSection + ".invite_timeout_seconds", 60)) * 1000L;
        invites.put(target, new Invite(inviter, System.currentTimeMillis() + timeout));
    }

    /**
     * @return the pending invite, or null if there is none or it expired
     */
    @Nullable
    public Invite getInvite(UUID target) {
        final Invite invite = invites.get(target);
        if (invite == null) return null;
        if (invite.expiresAt() < System.currentTimeMillis()) {
            invites.remove(target);
            return null;
        }
        return invite;
    }

    public void removeInvite(UUID target) {
        invites.remove(target);
    }

    /**
     * @return null on success, otherwise an error message
     */
    @Nullable
    public String teleport(Player player) {
        if (spawn == null) return "The arena has not been set up yet.";
        final me.pafias.pffa.objects.User user = plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) return "You cannot do this during a duel.";
        if (plugin.getSM().getCombatLogManager() != null && plugin.getSM().getCombatLogManager().isInCombat(player))
            return "You cannot do this while in combat.";
        player.teleport(spawn);
        // The arena works like any other arena: the player gets a kit (his last one, or the default) and the lobby
        // items (sword, compass, book, feather, ...) are replaced, instead of staying in the inventory.
        final org.bukkit.GameMode mode = player.getGameMode();
        if (user != null && mode != org.bukkit.GameMode.CREATIVE && mode != org.bukkit.GameMode.SPECTATOR) {
            me.pafias.pffa.objects.Kit kit = user.getLastKit();
            if (kit == null || (kit.hasPermission() && !player.hasPermission(kit.getPermission())))
                kit = plugin.getSM().getKitManager().getDefaultKit();
            if (kit != null && (!kit.hasPermission() || player.hasPermission(kit.getPermission()))) {
                kit.give(player);
                user.setLastKit(kit);
            } else {
                player.getInventory().clear(); // no kit available: at least don't keep the spawn items
            }
            user.heal(false);
            user.setInArena(true);
            final me.pafias.pffa.settings.SettingsManager lobbyItems = plugin.getSM().getSettingsManager();
            if (lobbyItems != null)
                lobbyItems.syncLobbyItems(player);
        }
        return null;
    }

}
