package me.pafias.pffa.listeners;

import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class JoinQuitListener implements Listener {

    private final pFFA plugin;

    public JoinQuitListener(pFFA plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        try {
            plugin.getSM().getUserManager().loadUser(event.getUniqueId());
        } catch (Exception ex) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, "An error occurred while loading your data. Please try again later.");
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onJoin(PlayerJoinEvent event) {
        try {
            plugin.getSM().getUserManager().addUser(event.getPlayer());
        } catch (Exception ex) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            event.getPlayer().kick(CC.a("An error occurred while loading your player/data. Please try again later."));
            return;
        }

        final Player player = event.getPlayer();
        player.setGameMode(GameMode.ADVENTURE);
        player.getInventory().clear();
        player.getActivePotionEffects().forEach(pe -> player.removePotionEffect(pe.getType()));
        player.setHealth(player.getMaxHealth());
        player.setFoodLevel(20);
        player.setSaturation(0);

        // Progression: daily reward reminder and achievements the player reached while offline
        me.pafias.putils.Tasks.runLaterSync(60L, () -> {
            if (!player.isOnline()) return;
            final var sm = plugin.getSM();
            if (sm.getDailyManager() != null) sm.getDailyManager().notifyOnJoin(player);
            if (sm.getAchievementManager() != null) sm.getAchievementManager().check(player, false);
        });
    }

    // Hide the vanilla "X joined the game" / "X left the game" messages (config: hide_join_quit_messages)
    @EventHandler(priority = EventPriority.HIGHEST)
    public void hideJoinMessage(PlayerJoinEvent event) {
        if (plugin.getConfig().getBoolean("hide_join_quit_messages", true))
            event.joinMessage(null);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void hideQuitMessage(PlayerQuitEvent event) {
        if (plugin.getConfig().getBoolean("hide_join_quit_messages", true))
            event.quitMessage(null);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onQuit(PlayerQuitEvent event) {
        plugin.getSM().getUserManager().removeUser(event.getPlayer());
    }

}
