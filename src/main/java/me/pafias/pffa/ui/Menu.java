package me.pafias.pffa.ui;

import me.pafias.putils.CC;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * A chest menu: every slot can have an item and a click handler. All menus are handled by {@link UiManager},
 * every click in them is cancelled.
 */
public final class Menu implements InventoryHolder {

    public record Click(Player player, InventoryClickEvent event) {
        public boolean left() {
            return event.getClick().isLeftClick();
        }

        public boolean right() {
            return event.getClick().isRightClick();
        }

        public boolean shift() {
            return event.getClick().isShiftClick();
        }
    }

    private final Inventory inventory;
    private final Map<Integer, Consumer<Click>> handlers = new HashMap<>();

    public Menu(String title, int rows) {
        this.inventory = Bukkit.createInventory(this, Math.max(1, Math.min(6, rows)) * 9, CC.a(title));
    }

    public Menu set(int slot, ItemStack item) {
        if (slot >= 0 && slot < inventory.getSize()) inventory.setItem(slot, item);
        return this;
    }

    public Menu set(int slot, ItemStack item, Consumer<Click> handler) {
        if (slot < 0 || slot >= inventory.getSize()) return this;
        inventory.setItem(slot, item);
        if (handler != null) handlers.put(slot, handler);
        return this;
    }

    /** Fills every empty slot with a grey pane. */
    public Menu fillEmpty() {
        final ItemStack filler = Items.filler();
        for (int i = 0; i < inventory.getSize(); i++)
            if (inventory.getItem(i) == null) inventory.setItem(i, filler);
        return this;
    }

    public int size() {
        return inventory.getSize();
    }

    public void open(Player player) {
        player.openInventory(inventory);
    }

    void handle(int slot, Click click) {
        final Consumer<Click> handler = handlers.get(slot);
        if (handler != null) handler.accept(click);
    }

    @NotNull
    @Override
    public Inventory getInventory() {
        return inventory;
    }
}
