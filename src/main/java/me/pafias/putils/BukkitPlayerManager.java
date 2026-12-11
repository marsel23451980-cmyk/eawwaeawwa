package me.pafias.putils;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

import java.util.UUID;

public final class BukkitPlayerManager {

    private BukkitPlayerManager() {
    }

    /** @param onlyCached if true, only already-known players are returned (null otherwise) */
    public static OfflinePlayer getOfflinePlayerByName(String name, boolean onlyCached) {
        if (name == null) return null;
        return onlyCached ? Bukkit.getOfflinePlayerIfCached(name) : Bukkit.getOfflinePlayer(name);
    }

    public static OfflinePlayer getOfflinePlayerByUUID(UUID uuid, boolean onlyCached) {
        if (uuid == null) return null;
        final OfflinePlayer player = Bukkit.getOfflinePlayer(uuid);
        return onlyCached && !player.hasPlayedBefore() && !player.isOnline() ? null : player;
    }

    /** Accepts either a UUID string or a player name (full lookup). */
    public static OfflinePlayer getOfflinePlayerByInput(String input) {
        return getOfflinePlayerByInput(input, false);
    }

    /** Accepts either a UUID string or a player name. */
    public static OfflinePlayer getOfflinePlayerByInput(String input, boolean onlyCached) {
        if (input == null) return null;
        try {
            return getOfflinePlayerByUUID(UUID.fromString(input), onlyCached);
        } catch (IllegalArgumentException ignored) {
            return getOfflinePlayerByName(input, onlyCached);
        }
    }
}
