package me.pafias.pffa.services;

import lombok.Getter;
import me.pafias.pffa.LobbyDetectionMode;
import me.pafias.pffa.util.Serializer;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.List;

public class LobbyManager {

    public LobbyManager(FileConfiguration config) {
        ffaWorlds = config.getStringList("ffa_worlds");
        lobbyConfig = config.getConfigurationSection("lobby");
        lobbySpawn = Serializer.parseConfigLocation("lobby.spawn");
        lobbyDetectionMode = LobbyDetectionMode.parse(lobbyConfig.getString("detection_mode"));

        final String xBounds = lobbyConfig.getString("x_bounds");
        final double xMin = Double.parseDouble(xBounds.split(",")[0]);
        final double xMax = Double.parseDouble(xBounds.split(",")[1]);
        final String yBounds = lobbyConfig.getString("y_bounds");
        final double yMin = Double.parseDouble(yBounds.split(",")[0]);
        final double yMax = Double.parseDouble(yBounds.split(",")[1]);
        final String zBounds = lobbyConfig.getString("z_bounds");
        final double zMin = Double.parseDouble(zBounds.split(",")[0]);
        final double zMax = Double.parseDouble(zBounds.split(",")[1]);
        lobbyBounds = new double[][]{{xMin, xMax}, {yMin, yMax}, {zMin, zMax}};

        hRadiusSquared = Math.pow(lobbyConfig.getInt("h_radius"), 2);
        vRadius = lobbyConfig.getInt("v_radius");
        itemsRadiusSquared = Math.pow(Math.max(1.0, config.getDouble("lobby.items_radius", 100.0)), 2);
    }

    @Getter
    private volatile Location lobbySpawn;

    public void setLobbySpawn(Location lobbySpawn) {
        this.lobbySpawn = lobbySpawn;
    }
    @Getter
    private List<String> ffaWorlds;
    private LobbyDetectionMode lobbyDetectionMode;
    private ConfigurationSection lobbyConfig;
    private double[][] lobbyBounds;
    private double hRadiusSquared;
    private int vRadius;
    private double itemsRadiusSquared;

    /** Distance (blocks) from the lobby spawn inside which a player counts as "in the lobby" for the lobby items. */
    private static final double LOBBY_CORE_SQUARED = 8.0 * 8.0;

    /**
     * True while the player is within {@code lobby.items_radius} blocks (default 100, 3D distance) of the lobby spawn.
     * This is the only rule that decides whether the lobby hotbar items (sword, compass, totem, book) are in the
     * inventory, independent of {@code detection_mode}.
     */
    public boolean isInItemZone(Player player) {
        final Location lobby = lobbySpawn;
        if (lobby == null || lobby.getWorld() == null) return false;
        final Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().equals(lobby.getWorld())) return false;
        return loc.distanceSquared(lobby) <= itemsRadiusSquared;
    }

    /** True when the player is standing practically on the lobby spawn (a few blocks), whatever else is going on. */
    public boolean isAtLobbyCore(Player player) {
        final Location lobby = lobbySpawn;
        if (lobby == null || lobby.getWorld() == null) return false;
        final Location loc = player.getLocation();
        if (loc.getWorld() == null || !loc.getWorld().equals(lobby.getWorld())) return false;
        return loc.distanceSquared(lobby) <= LOBBY_CORE_SQUARED;
    }

    public boolean isInSpawn(Player player) {
        if (lobbyDetectionMode == LobbyDetectionMode.NONE) return false;
        if (lobbySpawn == null) return false;

        if (!player.getWorld().equals(lobbySpawn.getWorld())) return false;

        final Location playerLocation = player.getLocation();
        if (lobbyDetectionMode == LobbyDetectionMode.Y_COORD) {
            // Everything above the lobby height used to count as "spawn" (even arenas on high terrain), and players
            // in the spawn can't hit or be hit. So it must also be near the lobby (lobby.items_radius).
            return playerLocation.getY() >= lobbySpawn.getY() - 1 && isInItemZone(player);
        } else if (lobbyDetectionMode == LobbyDetectionMode.BOUNDS) {
            final int x = playerLocation.getBlockX();
            final int y = playerLocation.getBlockY();
            final int z = playerLocation.getBlockZ();
            final double xMin = lobbyBounds[0][0];
            final double xMax = lobbyBounds[0][1];
            final double yMin = lobbyBounds[1][0];
            final double yMax = lobbyBounds[1][1];
            final double zMin = lobbyBounds[2][0];
            final double zMax = lobbyBounds[2][1];
            return (x > xMin && x < xMax) && (y > yMin && y < yMax) && (z > zMin && z < zMax);
        } else {
            final double distance = playerLocation.distanceSquared(lobbySpawn);
            final double yDiff = Math.abs(playerLocation.getY() - lobbySpawn.getY());
            return distance <= hRadiusSquared && yDiff <= vRadius;
        }
    }

}
