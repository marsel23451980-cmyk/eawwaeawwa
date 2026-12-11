package me.pafias.pffa.npcs.citizens;

import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;

public class CitizensNpcListener implements Listener {

    private final pFFA plugin;

    private final CitizensNpcManager npcManager;

    public CitizensNpcListener(pFFA plugin, CitizensNpcManager npcManager) {
        this.plugin = plugin;
        this.npcManager = npcManager;
    }

    @EventHandler
    public void onInteract(PlayerInteractAtEntityEvent event) {
        final boolean ffaWorld = plugin.getFfaWorlds().contains(event.getPlayer().getWorld().getName());
        User user = plugin.getSM().getUserManager().getUser(event.getPlayer());
        if (user == null) return;
        // outside of the ffa worlds only portal npcs (the way back from another world) react
        boolean cancel = ffaWorld
                ? npcManager.trigger(event.getRightClicked(), event.getRightClicked().getCustomName(), user, false)
                : npcManager.triggerPortalOnly(event.getRightClicked(), user);
        if (cancel)
            event.setCancelled(true);
    }

    @EventHandler
    public void onClick(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player damager)) return;
        final boolean ffaWorld = plugin.getFfaWorlds().contains(damager.getWorld().getName());
        User user = plugin.getSM().getUserManager().getUser(damager);
        if (user == null) return;
        boolean cancel = ffaWorld
                ? npcManager.trigger(event.getEntity(), event.getEntity().getCustomName(), user, true)
                : npcManager.triggerPortalOnly(event.getEntity(), user);
        if (cancel) {
            event.setCancelled(true);
            event.setDamage(0);
        }
    }

}
