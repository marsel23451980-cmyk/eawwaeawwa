package me.pafias.pffa.settings;

import org.bukkit.Material;

/** The items that live in the hotbar while a player is in the spawn. Their slots can be rearranged. */
public enum HotbarItem {

    SWORD("sword", "&aFFA menu sword", Material.DIAMOND_SWORD, 1, true),
    BOOK("book", "&dSettings book", Material.ENCHANTED_BOOK, 9, false),
    BATTLEPASS("battlepass", "&6Battle Pass", Material.TOTEM_OF_UNDYING, 5, true),
    FEATHER("feather", "&bQuick respawn feather", Material.FEATHER, 3, true),
    COSMETICS("cosmetics", "&bCosmetics compass", Material.COMPASS, 7, true);

    private final String id;
    private final String title;
    private final Material icon;
    private final int defaultSlot;
    private final boolean hideable;

    HotbarItem(String id, String title, Material icon, int defaultSlot, boolean hideable) {
        this.id = id;
        this.title = title;
        this.icon = icon;
        this.defaultSlot = defaultSlot;
        this.hideable = hideable;
    }

    public String getId() {
        return id;
    }

    public String getTitle() {
        return title;
    }

    public Material getIcon() {
        return icon;
    }

    /** Hotbar slot 1-9 used until somebody changes it. */
    public int getDefaultSlot() {
        return defaultSlot;
    }

    /** The settings book can't be hidden by players (they would lose access to the menu). */
    public boolean isHideable() {
        return hideable;
    }

    /** Key in the player's saved settings. */
    public String dataKey() {
        return "hotbar_" + id;
    }
}
