package me.pafias.pffa.listeners;

import me.pafias.pffa.battlepass.BattlePassManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.settings.HotbarItem;
import me.pafias.pffa.settings.SettingsManager;
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityResurrectEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.List;

/**
 * While a player stands in the spawn/lobby he has a Totem of Undying in the 5th slot of his hotbar.
 * Using it (right or left click) opens the Battle Pass menu. The totem is removed as soon as the player
 * leaves the spawn (kits replace the whole inventory anyway), and it can't be moved, dropped or used as a real totem.
 */
public class BattlePassItemListener implements Listener {

    /** 5th hotbar slot (slots are counted from 0). */
    public static final int SLOT = 4;

    private final pFFA plugin;
    private final NamespacedKey key;
    private BukkitTask task;

    public BattlePassItemListener(pFFA plugin) {
        this.plugin = plugin;
        this.key = new NamespacedKey(plugin, "battlepass_item");
    }

    /** Starts the task that gives / removes the totem when a player enters / leaves the spawn. */
    public void start() {
        task = Tasks.runRepeatingSync(20L, 10L, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) update(player);
        });
    }

    public void stop() {
        if (task != null) task.cancel();
        org.bukkit.event.HandlerList.unregisterAll(this);
    }

    // ------------------------------------------------------------------ item

    private ItemStack create() {
        final ItemStack item = new ItemStack(Material.TOTEM_OF_UNDYING);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(LegacyComponentSerializer.legacyAmpersand().deserialize("&6&lBattle Pass")
                .decoration(TextDecoration.ITALIC, false));
        meta.lore(List.<Component>of(
                LegacyComponentSerializer.legacyAmpersand().deserialize("&7Click to open the Battle Pass")
                        .decoration(TextDecoration.ITALIC, false)));
        meta.getPersistentDataContainer().set(key, PersistentDataType.BYTE, (byte) 1);
        item.setItemMeta(meta);
        return item;
    }

    public boolean isBattlePassItem(ItemStack item) {
        if (item == null || item.getType() != Material.TOTEM_OF_UNDYING || !item.hasItemMeta()) return false;
        return item.getItemMeta().getPersistentDataContainer().has(key, PersistentDataType.BYTE);
    }

    private boolean shouldHave(Player player) {
        if (!player.isOnline() || player.isDead()) return false;
        if (player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR) return false;
        if (!player.hasPermission("ffa.battlepass")) return false;
        if (plugin.getSM().getBattlePassManager() == null) return false;
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user == null || user.isSpectating() || user.isInDuel()) return false;
        // only within lobby.items_radius (100 blocks) of the lobby and not on an arena
        return user.isInLobbyItemZone();
    }

    /** Gives the totem in the spawn and takes it away outside of it. */
    public void update(Player player) {
        final PlayerInventory inventory = player.getInventory();
        final SettingsManager settings = plugin.getSM().getSettingsManager();
        // slot chosen in the hotbar panel (0-based); -1 = the player hid the item
        final int slot = settings == null ? SLOT : settings.getHotbarSlot(player, HotbarItem.BATTLEPASS) - 1;
        if (shouldHave(player) && slot >= 0) {
            final ItemStack[] contents = inventory.getContents();
            for (int i = 0; i < contents.length; i++)
                if (i != slot && isBattlePassItem(contents[i])) inventory.setItem(i, null);
            final ItemStack current = inventory.getItem(slot);
            if (current == null || current.getType() == Material.AIR)
                inventory.setItem(slot, create());
        } else {
            final ItemStack[] contents = inventory.getContents();
            for (int i = 0; i < contents.length; i++)
                if (isBattlePassItem(contents[i])) inventory.setItem(i, null);
        }
    }

    // ------------------------------------------------------------------ listeners

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        final Player player = event.getPlayer();
        Tasks.runLaterSync(3L, () -> update(player));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        final Player player = event.getPlayer();
        Tasks.runLaterSync(8L, () -> update(player));
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() == Action.PHYSICAL) return;
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!isBattlePassItem(event.getItem())) return;
        event.setCancelled(true);
        final Player player = event.getPlayer();
        final BattlePassManager manager = plugin.getSM().getBattlePassManager();
        if (manager == null) {
            player.sendMessage(org.bukkit.ChatColor.RED + "The battle pass is unavailable right now.");
            return;
        }
        manager.openMenu(player, BattlePassManager.Track.FREE);
    }

    /** The item must never work as a real totem. */
    @EventHandler
    public void onResurrect(EntityResurrectEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (isBattlePassItem(player.getInventory().getItemInMainHand())
                || isBattlePassItem(player.getInventory().getItemInOffHand()))
            event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (player.getGameMode() == GameMode.CREATIVE) return;
        boolean touches = isBattlePassItem(event.getCurrentItem()) || isBattlePassItem(event.getCursor());
        if (!touches && event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0)
            touches = isBattlePassItem(player.getInventory().getItem(event.getHotbarButton()));
        if (!touches && event.getClick() == ClickType.SWAP_OFFHAND)
            touches = isBattlePassItem(player.getInventory().getItemInOffHand());
        if (touches) event.setCancelled(true);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (player.getGameMode() == GameMode.CREATIVE) return;
        if (isBattlePassItem(event.getOldCursor())) event.setCancelled(true);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (isBattlePassItem(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (isBattlePassItem(event.getMainHandItem()) || isBattlePassItem(event.getOffHandItem()))
            event.setCancelled(true);
    }

}
