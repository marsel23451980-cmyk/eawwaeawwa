package me.pafias.putils.builders;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.List;

public class ModernItemBuilder {

    private final Material material;
    private Component name;
    private List<Component> lore;

    public ModernItemBuilder(Material material) {
        this.material = material;
    }

    public ModernItemBuilder setName(Component name) {
        this.name = name;
        return this;
    }

    public ModernItemBuilder setLore(List<Component> lore) {
        this.lore = lore;
        return this;
    }

    public ItemStack build() {
        final ItemStack item = new ItemStack(material);
        final ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (name != null) meta.displayName(name);
            if (lore != null) meta.lore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}
