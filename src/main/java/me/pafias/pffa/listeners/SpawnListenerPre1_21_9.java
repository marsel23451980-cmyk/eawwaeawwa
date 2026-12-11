package me.pafias.pffa.listeners;

import me.pafias.pffa.pFFA;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.spigotmc.event.player.PlayerSpawnLocationEvent;

public class SpawnListenerPre1_21_9 implements Listener {

    private final pFFA plugin;

    public SpawnListenerPre1_21_9(pFFA plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onSpawn(PlayerSpawnLocationEvent event) {
        final Location lobby = plugin.getLobbySpawn();
        if (lobby != null && lobby.getWorld() != null)
            event.setSpawnLocation(lobby);
    }

}
