package me.pafias.pffa.ui;

import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** One listener for every {@link Menu} and every chat {@link Ui#prompt prompt} of the plugin. */
public class UiManager implements Listener {

    public UiManager(pFFA plugin) {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    public void shutdown() {
        Ui.PROMPTS.clear();
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof Menu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;
        if (event.getClickedInventory() == null || event.getClickedInventory() != event.getView().getTopInventory()) return;
        try {
            menu.handle(event.getRawSlot(), new Menu.Click(player, event));
        } catch (Throwable t) {
            pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Menu click failed", t);
            player.sendMessage(CC.t("&cSomething went wrong. Tell an admin."));
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Menu) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        final Ui.Prompt prompt = Ui.PROMPTS.remove(event.getPlayer().getUniqueId());
        if (prompt == null) return;
        event.setCancelled(true);
        final String message = event.getMessage().trim();
        final Player player = event.getPlayer();
        me.pafias.putils.Tasks.runSync(() -> {
            try {
                if (message.equalsIgnoreCase("cancel")) {
                    player.sendMessage(CC.t("&7Cancelled."));
                    if (prompt.cancel() != null) prompt.cancel().run();
                } else {
                    prompt.done().accept(message);
                }
            } catch (Throwable t) {
                pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Prompt failed", t);
                player.sendMessage(CC.t("&cSomething went wrong. Tell an admin."));
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Ui.PROMPTS.remove(event.getPlayer().getUniqueId());
    }
}
