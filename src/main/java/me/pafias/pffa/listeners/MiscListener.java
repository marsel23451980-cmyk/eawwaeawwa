package me.pafias.pffa.listeners;

import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.Spawn;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import net.kyori.adventure.text.Component;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.EnumSet;
import java.util.Set;

public class MiscListener implements Listener {

    private final pFFA plugin;

    public MiscListener(pFFA plugin) {
        this.plugin = plugin;

        cleanArrows = plugin.getConfig().getBoolean("clean_arrows");
        interactivePlates = plugin.getConfig().getBoolean("interactive_pressureplates");

        final ConfigurationSection quickRespawnConfig = plugin.getConfig().getConfigurationSection("death.quick_respawn");
        quickRespawnEnabled = quickRespawnConfig.getBoolean("enabled");
        quickRespawnPermission = quickRespawnConfig.getString("permission");
        quickRespawnMaterial = Material.getMaterial(quickRespawnConfig.getString("item.material"));
        quickRespawnName = CC.a(quickRespawnConfig.getString("item.name"));
        quickRespawnSingleAction = quickRespawnConfig.getBoolean("single_action");

        preventDifferentKitPvp = plugin.getConfig().getBoolean("prevent_different_kit_pvp");
    }

    private static final Set<Material> PLATES = EnumSet.noneOf(Material.class);

    static {
        for (Material material : Material.values())
            if (material.name().endsWith("_PRESSURE_PLATE"))
                PLATES.add(material);
    }

    private boolean cleanArrows, interactivePlates;

    private boolean quickRespawnSingleAction, quickRespawnEnabled;
    private String quickRespawnPermission;
    private Component quickRespawnName;
    private Material quickRespawnMaterial;

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent event) {
        if (event.getEntityType() != EntityType.ARROW) return;
        if (!cleanArrows) return;
        if (!plugin.getFfaWorlds().contains(event.getEntity().getWorld().getName())) return;
        event.getEntity().remove();
    }

    @EventHandler
    public void onPressurePlate(PlayerInteractEvent event) {
        if (event.getAction() != Action.PHYSICAL) return;
        if (event.getClickedBlock() == null) return;
        if (!PLATES.contains(event.getClickedBlock().getType())) return;
        if (!interactivePlates) return;
        if (!plugin.getFfaWorlds().contains(event.getPlayer().getWorld().getName())) return;
        final User user = plugin.getSM().getUserManager().getUser(event.getPlayer());
        if (user != null && user.isInSpawn())
            event.getPlayer().setVelocity(event.getPlayer().getLocation().getDirection().multiply(2));
    }

    @EventHandler
    public void onQuickRespawn(PlayerInteractEvent event) {
        if (!quickRespawnEnabled) return;
        if (!event.hasItem() || event.getAction() == Action.PHYSICAL) return;
        // PlayerInteractEvent fires once per hand: only handle the main hand, otherwise the kit is given twice
        if (event.getHand() != EquipmentSlot.HAND) return;
        final ItemStack item = event.getItem();
        if (item.getType() != quickRespawnMaterial) return;
        if (!item.hasItemMeta()) return;
        if (!event.getPlayer().hasPermission(quickRespawnPermission)) return;
        final ItemMeta meta = item.getItemMeta();
        if (!meta.hasDisplayName()) return;
        if (!meta.displayName().equals(quickRespawnName))
            return;
        final User user = plugin.getSM().getUserManager().getUser(event.getPlayer());
        if (user == null) return;
        if (user.isInDuel()) return;
        // Not a free refill in the middle of a fight
        if (plugin.getSM().getCombatLogManager().isInCombat(event.getPlayer())) return;
        // Both left and right click respawn the player with the last chosen kit and spawn
        // (falling back to the defaults if nothing was chosen yet)
        Kit kit = user.getLastKit();
        Spawn spawn = user.getLastSpawn();
        if (kit == null)
            kit = plugin.getSM().getKitManager().getDefaultKit();
        if (spawn == null)
            spawn = plugin.getSM().getSpawnManager().getDefaultSpawn();
        if (kit == null || spawn == null) return;
        kit.give(user.getPlayer());
        spawn.teleport(user.getPlayer());
        user.heal(false);
        // he is on an arena now: the lobby items (feather, sword, ...) must not come back
        user.setInArena(true);
        final me.pafias.pffa.settings.SettingsManager lobbyItems = plugin.getSM().getSettingsManager();
        if (lobbyItems != null)
            lobbyItems.syncLobbyItems(user.getPlayer());
    }

    private final boolean preventDifferentKitPvp;

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event){
        if(!preventDifferentKitPvp) return;

        if(!(event.getEntity() instanceof Player damaged)) return;
        final User damagedUser = plugin.getSM().getUserManager().getUser(damaged);
        if(damagedUser == null) return;

        final User damagerUser;
        if(event.getDamager() instanceof Player damager)
            damagerUser = plugin.getSM().getUserManager().getUser(damager);
        else if(event.getDamager() instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter)
            damagerUser = plugin.getSM().getUserManager().getUser(shooter);
        else
            damagerUser = null;
        if(damagerUser == null) return;
        if(damagerUser.isInDuel() || damagedUser.isInDuel()) return; // duels are handled by the DuelManager

        if (!plugin.getFfaWorlds().contains(event.getDamager().getWorld().getName())) return;

        if(damagerUser.getLastKit() != damagedUser.getLastKit() && damagerUser.getPlayer().getGameMode() != GameMode.CREATIVE){
            event.setCancelled(true);
            damagerUser.getPlayer().sendMessage(CC.t("&cYou can only pvp with players using the same kit as you."));
        }
    }

}
