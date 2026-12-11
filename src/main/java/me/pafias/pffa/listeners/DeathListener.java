package me.pafias.pffa.listeners;

import me.clip.placeholderapi.PlaceholderAPI;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import me.pafias.putils.builders.ModernItemBuilder;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class DeathListener implements Listener {

    private final pFFA plugin;

    public DeathListener(pFFA plugin) {
        this.plugin = plugin;

        healKillerOnDeath = plugin.getConfig().getBoolean("death.heal_killer");

        killstreakBroadcasts = new HashMap<>();
        try {
            final ConfigurationSection config = plugin.getConfig().getConfigurationSection("death.killstreak_broadcasts");
            if (config.getBoolean("enabled")) {
                final ConfigurationSection data = config.getConfigurationSection("data");
                final Set<String> list = data.getKeys(false);
                for (String s : list) {
                    try {
                        int kills = Integer.parseInt(s);
                        List<String> messages = data.getStringList(s);
                        killstreakBroadcasts.put(kills, messages);
                    } catch (NumberFormatException ex) {
                        me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
                        plugin.getLogger().warning("Invalid killstreak number: " + s);
                    }
                }
            }
        } catch (Exception ex) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getLogger().warning("Failed to load killstreak broadcasts, disabling feature.");
        }

        try {
            final ConfigurationSection config = plugin.getConfig().getConfigurationSection("death.quick_respawn");
            quickRespawnEnabled = config.getBoolean("enabled");
            quickRespawnPermission = config.getString("permission");
            quickRespawnItem = new ModernItemBuilder(Material.getMaterial(config.getString("item.material")))
                    .setName(CC.a(config.getString("item.name")))
                    .setLore(CC.af(config.getStringList("item.lore")))
                    .build();
        } catch (Exception ex) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", ex);
            plugin.getLogger().warning("Failed to load quick respawn item, disabling feature.");
        }
    }

    private final Map<Integer, List<String>> killstreakBroadcasts;

    private void handleKillstreakBroadcast(User user) {
        final List<String> messages = killstreakBroadcasts.get(user.getCurrentKillstreak());
        if (messages == null || messages.isEmpty())
            return;
        for (String message : messages) {
            try {
                message = PlaceholderAPI.setPlaceholders(user.getPlayer(), message);
            } catch (NoClassDefFoundError ignored) {
                // PlaceholderAPI is an optional dependency
            }
            plugin.getServer().broadcast(CC.af(message, user.getName()));
        }
    }

    private final boolean healKillerOnDeath;

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (!plugin.getFfaWorlds().contains(event.getEntity().getLocation().getWorld().getName()))
            return;
        final User user = plugin.getSM().getUserManager().getUser(event.getEntity());
        if (user != null && user.isInDuel())
            return; // /ft10 duels are handled by the DuelManager and never count towards FFA stats
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.getEntity().getInventory().clear();
        for (PotionEffect pe : event.getEntity().getActivePotionEffects())
            event.getEntity().removePotionEffect(pe.getType());
        event.getEntity().setFoodLevel(20);
        event.getEntity().setSaturation(0);
        final int victimStreak = user == null ? 0 : user.getCurrentKillstreak(); // before the death resets it
        // Every death counts, also deaths without a killer (/kill, fall damage, void, ...)
        if (user != null)
            user.addDeath();
        final me.pafias.pffa.achievements.AchievementManager achievements = plugin.getSM().getAchievementManager();
        if (achievements != null && user != null && user.getPlayer() != null)
            achievements.check(user.getPlayer(), true);
        final Player killerPlayer = event.getEntity().getKiller();
        if (killerPlayer != null && !killerPlayer.equals(event.getEntity())) {
            if (healKillerOnDeath)
                killerPlayer.setHealth(killerPlayer.getMaxHealth());
            final User killer = plugin.getSM().getUserManager().getUser(killerPlayer);
            if (killer != null) {
                killer.addKill();
                handleKillstreakBroadcast(killer);
                // Kill animation (/animations): the killer's choice is played where the victim died
                final me.pafias.pffa.animations.AnimationManager animations = plugin.getSM().getAnimationManager();
                if (animations != null)
                    animations.playKill(killerPlayer, event.getEntity());
                // Kill sound (/killsounds), quests, achievements and guild wars
                try {
                    final var sm = plugin.getSM();
                    if (sm.getKillSoundManager() != null)
                        sm.getKillSoundManager().playKill(killerPlayer, event.getEntity());
                    if (sm.getQuestManager() != null)
                        sm.getQuestManager().onKill(killerPlayer, killer.getCurrentKillstreak(), victimStreak);
                    if (sm.getGuildWarManager() != null)
                        sm.getGuildWarManager().onKill(killerPlayer, event.getEntity());
                    if (sm.getAchievementManager() != null)
                        sm.getAchievementManager().check(killerPlayer, true);
                } catch (Throwable t) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, "Kill hooks failed", t);
                }
                if (killer.getLastKit() != null)
                    killer.getLastKit().give(killer.getPlayer());
            }
        }
        // Guild stats (kills/deaths of the guilds); killing a guildmate never counts
        final me.pafias.pffa.guilds.GuildManager guilds = plugin.getSM().getGuildManager();
        if (guilds != null) {
            final boolean hasKiller = killerPlayer != null && !killerPlayer.equals(event.getEntity());
            guilds.recordDeath(hasKiller ? killerPlayer.getUniqueId() : null, event.getEntity().getUniqueId());
        }
    }

    private boolean quickRespawnEnabled;
    private String quickRespawnPermission;
    private ItemStack quickRespawnItem = null;

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        if (!plugin.getFfaWorlds().contains(event.getPlayer().getLocation().getWorld().getName()))
            return;
        final User respawnUser = plugin.getSM().getUserManager().getUser(event.getPlayer());
        if (respawnUser != null && respawnUser.isInDuel())
            return; // the DuelManager decides where duelists respawn
        if (plugin.getLobbySpawn() != null)
            event.setRespawnLocation(plugin.getLobbySpawn());
        if (respawnUser != null)
            respawnUser.setInArena(false); // respawning in the lobby: the lobby items belong to him again
        event.getPlayer().setFoodLevel(20);
        event.getPlayer().setSaturation(0);
        final me.pafias.pffa.settings.SettingsManager settings = plugin.getSM().getSettingsManager();
        if (settings != null) {
            // feather + settings book + battle pass totem, each in its own (configurable) hotbar slot.
            // Second pass a bit later in case something else touched the inventory right after the respawn.
            final Player player = event.getPlayer();
            Tasks.runLaterSync(3, () -> settings.giveRespawnHotbar(player));
            Tasks.runLaterSync(20, () -> {
                if (!player.isOnline() || player.isDead()) return;
                settings.syncLobbyItems(player);
            });
            return;
        }
        if (quickRespawnItem != null) {
            if (quickRespawnEnabled && event.getPlayer().hasPermission(quickRespawnPermission))
                Tasks.runLaterSync(5, () -> event.getPlayer().getInventory().addItem(quickRespawnItem));
        }
    }

}
