package me.pafias.pffa.cases;

import me.pafias.pffa.pFFA;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Lidded;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The Ender Chests that open the cases. Every chest is linked to one case ({@code /cases createchest <case>}),
 * has the name of that case hanging above it, and right-clicking it opens the one case menu (a chest in the middle,
 * click it to open the case if you have a key). The lid stays open while the player is in the menu.
 */
public class CaseChestListener implements Listener {

    private final pFFA plugin;
    private final CaseManager manager;
    /** Who is looking at which chest (to close the lid when the last one leaves). */
    private final Map<UUID, Location> chestOf = new ConcurrentHashMap<>();
    private BukkitTask particleTask;
    private final BukkitTask hologramTask;
    /** Chest key to the floating name above it. */
    private final Map<String, java.util.UUID> holograms = new HashMap<>();
    /** What each floating name currently shows (so it is only rewritten when the case is renamed). */
    private final Map<String, String> hologramText = new HashMap<>();

    public CaseChestListener(pFFA plugin, CaseManager manager) {
        this.plugin = plugin;
        this.manager = manager;
        if (plugin.getConfig().getBoolean("cases.chest_particles", true))
            particleTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickParticles, 40L, 10L);
        hologramTask = Bukkit.getScheduler().runTaskTimer(plugin, this::refreshHolograms, 20L, 40L);
    }

    public void shutdown() {
        if (particleTask != null) particleTask.cancel();
        hologramTask.cancel();
        for (java.util.UUID id : new ArrayList<>(holograms.values())) {
            final Entity entity = Bukkit.getEntity(id);
            if (entity != null) entity.remove();
        }
        holograms.clear();
        hologramText.clear();
        for (UUID uuid : new ArrayList<>(chestOf.keySet()))
            release(uuid);
    }

    private boolean isCaseChest(Block block) {
        return block.getType() == Material.ENDER_CHEST && manager.isCaseChest(block);
    }

    // ------------------------------------------------------------------ opening

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        final Block block = event.getClickedBlock();
        if (block == null || !isCaseChest(block)) return;
        // Never the vanilla ender chest inventory here; the off hand fires the event a second time
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;

        final Player player = event.getPlayer();
        final CaseDefinition def = manager.getChestCase(block);
        if (def == null) {
            if (player.hasPermission(CaseManager.ADMIN_PERMISSION))
                manager.send(player, "&7This chest is not linked to a case. Run &f/cases createchest <case> &7while looking at it.");
            else
                manager.send(player, "&cThis chest is not set up yet.");
            return;
        }
        if (!player.hasPermission("ffa.cases")) {
            manager.send(player, "&cYou can't open cases.");
            return;
        }
        chestOf.put(player.getUniqueId(), block.getLocation());
        setLid(block, true);
        if (!manager.gui().open(player, def)) release(player.getUniqueId());
    }

    private void setLid(Block block, boolean open) {
        try {
            final BlockState state = block.getState(false);
            if (state instanceof Lidded lidded) {
                if (open) lidded.open();
                else lidded.close();
            }
        } catch (Throwable ignored) {
            // The lid is only decoration
        }
    }

    private static boolean sameBlock(Location a, Location b) {
        return a.getWorld() == b.getWorld() && a.getBlockX() == b.getBlockX()
                && a.getBlockY() == b.getBlockY() && a.getBlockZ() == b.getBlockZ();
    }

    private void release(UUID uuid) {
        final Location location = chestOf.remove(uuid);
        if (location == null || location.getWorld() == null) return;
        for (Location other : chestOf.values())
            if (sameBlock(other, location)) return; // somebody else is still looking into it
        setLid(location.getBlock(), false);
    }

    @EventHandler
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player player)) return;
        final UUID uuid = player.getUniqueId();
        if (!chestOf.containsKey(uuid)) return;
        // Going from the list to the roulette closes one menu and opens the next: wait a moment before closing the lid
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            final Player now = Bukkit.getPlayer(uuid);
            if (now != null && now.isOnline() && CaseGui.isCaseInventory(now.getOpenInventory().getTopInventory())) return;
            release(uuid);
        }, 2L);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        release(event.getPlayer().getUniqueId());
    }

    // ------------------------------------------------------------------ protection

    @EventHandler(priority = EventPriority.HIGH)
    public void onBreak(BlockBreakEvent event) {
        final Block block = event.getBlock();
        if (block.getType() != Material.ENDER_CHEST || !manager.isCaseChest(block)) return;
        final Player player = event.getPlayer();
        if (player.hasPermission(CaseManager.ADMIN_PERMISSION) && player.isSneaking()) {
            manager.removeChest(block);
            manager.send(player, "&cCase chest removed.");
            return;
        }
        event.setCancelled(true);
        if (player.hasPermission(CaseManager.ADMIN_PERMISSION))
            manager.send(player, "&7This is a case chest. Sneak while breaking it (or /cases removechest) to remove it.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> b.getType() == Material.ENDER_CHEST && manager.isCaseChest(b));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExplode(BlockExplodeEvent event) {
        event.blockList().removeIf(b -> b.getType() == Material.ENDER_CHEST && manager.isCaseChest(b));
    }

    // ------------------------------------------------------------------ decoration

    private void tickParticles() {
        for (String key : manager.getChestKeys()) {
            final Location location = CaseManager.parseChestKey(key);
            if (location == null || location.getWorld() == null) continue;
            if (!location.getWorld().isChunkLoaded(location.getBlockX() >> 4, location.getBlockZ() >> 4)) continue;
            location.getWorld().spawnParticle(Particle.PORTAL, location.clone().add(0.5, 1.0, 0.5), 8, 0.3, 0.3, 0.3, 0.4);
        }
    }

    // ------------------------------------------------------------------ the case name above each chest

    /** Creates, updates and removes the floating names so they match the registered chests. Cheap; runs every 2 seconds. */
    public void refreshHolograms() {
        final Map<String, String> chests = manager.getChests();

        // chests that were removed
        for (String key : new ArrayList<>(holograms.keySet())) {
            if (chests.containsKey(key)) continue;
            removeHologram(key);
        }

        for (Map.Entry<String, String> entry : chests.entrySet()) {
            final String key = entry.getKey();
            final CaseDefinition def = manager.getCase(entry.getValue());
            if (def == null) {
                removeHologram(key);
                continue;
            }
            final Location chest = CaseManager.parseChestKey(key);
            if (chest == null || chest.getWorld() == null) continue;
            if (!chest.getWorld().isChunkLoaded(chest.getBlockX() >> 4, chest.getBlockZ() >> 4)) continue;
            if (chest.getBlock().getType() != Material.ENDER_CHEST) {
                removeHologram(key);
                continue;
            }

            final Entity existing = holograms.containsKey(key) ? Bukkit.getEntity(holograms.get(key)) : null;
            if (existing instanceof TextDisplay display && existing.isValid()) {
                if (!def.display().equals(hologramText.get(key))) {
                    display.text(CaseManager.text(def.display()));
                    hologramText.put(key, def.display());
                }
                continue;
            }

            final Location at = chest.clone().add(0.5, 1.45, 0.5);
            final TextDisplay created = chest.getWorld().spawn(at, TextDisplay.class, d -> {
                d.text(CaseManager.text(def.display()));
                d.setBillboard(Display.Billboard.CENTER);
                d.setDefaultBackground(false);
                d.setShadowed(true);
                d.setPersistent(false); // never saved with the world, so no leftovers after a crash
                d.setInvulnerable(true);
            });
            holograms.put(key, created.getUniqueId());
            hologramText.put(key, def.display());
        }
    }

    private void removeHologram(String key) {
        final java.util.UUID id = holograms.remove(key);
        hologramText.remove(key);
        if (id == null) return;
        final Entity entity = Bukkit.getEntity(id);
        if (entity != null) entity.remove();
    }

}
