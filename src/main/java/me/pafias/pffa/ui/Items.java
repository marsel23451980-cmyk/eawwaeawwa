package me.pafias.pffa.ui;

import me.pafias.putils.CC;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Small item helpers for the menus. '&' colour codes work everywhere. */
public final class Items {

    private Items() {
    }

    public static ItemStack of(Material material, String name, String... lore) {
        return of(material, name, Arrays.asList(lore));
    }

    public static ItemStack of(Material material, String name, List<String> lore) {
        final ItemStack item = new ItemStack(material == null || !material.isItem() ? Material.PAPER : material);
        final ItemMeta meta = item.getItemMeta();
        meta.displayName(CC.a(name));
        final List<Component> lines = new ArrayList<>();
        for (String line : lore) lines.add(line == null || line.isEmpty() ? Component.empty() : CC.a(line));
        meta.lore(lines);
        meta.addItemFlags(ItemFlag.values());
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack glow(ItemStack item) {
        final ItemMeta meta = item.getItemMeta();
        meta.setEnchantmentGlintOverride(true);
        item.setItemMeta(meta);
        return item;
    }

    public static ItemStack amount(ItemStack item, int amount) {
        item.setAmount(Math.max(1, Math.min(64, amount)));
        return item;
    }

    public static ItemStack filler() {
        return of(Material.GRAY_STAINED_GLASS_PANE, " ");
    }

    public static ItemStack back() {
        return of(Material.ARROW, "&cBack");
    }

    /** @return the material or the fallback when the name is not an item */
    public static Material material(String name, Material fallback) {
        if (name == null) return fallback;
        final Material material = Material.matchMaterial(name.trim().toUpperCase(Locale.ROOT).replace(' ', '_'));
        return material == null || !material.isItem() || material.isAir() ? fallback : material;
    }

    public static String bar(int current, int required) {
        final int total = 20;
        final int filled = required <= 0 ? total : (int) Math.min(total, (long) Math.max(0, current) * total / required);
        return "&a" + "|".repeat(filled) + "&8" + "|".repeat(total - filled);
    }

    /** "SOME_NAME" -> "Some Name" */
    public static String pretty(String key) {
        final StringBuilder out = new StringBuilder();
        for (String part : key.toLowerCase(Locale.ROOT).replace('-', '_').split("_")) {
            if (part.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return out.toString();
    }

    /** Slot of the n-th cell of a grid that has {@code perRow} cells per row, starting at row {@code startRow}. */
    public static int grid(int index, int perRow, int startRow) {
        final int offset = (9 - perRow) / 2;
        return (startRow + index / perRow) * 9 + offset + index % perRow;
    }
}
