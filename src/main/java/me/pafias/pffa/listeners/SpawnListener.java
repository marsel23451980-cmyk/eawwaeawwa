package me.pafias.pffa.listeners;

import io.papermc.paper.event.player.AsyncPlayerSpawnLocationEvent;
import me.pafias.pffa.pFFA;
import org.bukkit.Location;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class SpawnListener implements Listener {

    private final pFFA plugin;

    public SpawnListener(pFFA plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onSpawn(AsyncPlayerSpawnLocationEvent event) {
        final Location lobby = plugin.getLobbySpawn();
        if (lobby != null && lobby.getWorld() != null)
            event.setSpawnLocation(lobby);
    }

}
