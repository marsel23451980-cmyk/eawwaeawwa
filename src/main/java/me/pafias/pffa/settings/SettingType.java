package me.pafias.pffa.settings;

import java.util.List;

/**
 * What a setting does. The four built-in types have their behaviour coded in {@link SettingsManager};
 * {@link #CUSTOM} settings have no behaviour of their own: they only store the player's choice
 * (readable with the %ffa_setting_&lt;id&gt;% placeholder) and can run commands when an option is picked.
 */
public enum SettingType {

    /** Shows the ping of other players under their nametag. */
    PING,
    /** Allows/blocks private messages (/msg, /tell, /w, ...) sent to the player. */
    PRIVATE_MESSAGES,
    /** Fixed day/night for the player only. */
    TIME,
    /** Which kill (death) messages the player sees: all / self / none. */
    KILL_MESSAGES,
    /** Opens the panel where the player arranges the hotbar items (settings book, battle pass, feather). */
    HOTBAR,
    /** Admin-made setting. */
    CUSTOM;

    // option ids of the built-in types
    public static final String PING_SHOWN = "shown";
    public static final String PING_HIDDEN = "hidden";
    public static final String PM_ALLOWED = "allowed";
    public static final String PM_BLOCKED = "blocked";
    public static final String TIME_SERVER = "server";
    public static final String TIME_DAY = "day";
    public static final String TIME_NIGHT = "night";
    public static final String KILL_ALL = "all";
    public static final String KILL_SELF = "self";
    public static final String KILL_NONE = "none";
    public static final String HOTBAR_OPEN = "open";

    public static SettingType parse(String name) {
        if (name == null) return CUSTOM;
        try {
            return valueOf(name.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return CUSTOM;
        }
    }

    public boolean isBuiltIn() {
        return this != CUSTOM;
    }

    /** The default option list of a type (used when the config has none, and for new custom settings). */
    public List<SettingOption> defaultOptions() {
        return switch (this) {
            case PING -> List.of(
                    new SettingOption(PING_HIDDEN, "&cHidden", "GRAY_DYE"),
                    new SettingOption(PING_SHOWN, "&aShown", "LIME_DYE"));
            case PRIVATE_MESSAGES -> List.of(
                    new SettingOption(PM_ALLOWED, "&aAllowed", "WRITABLE_BOOK"),
                    new SettingOption(PM_BLOCKED, "&cBlocked", "BARRIER"));
            case TIME -> List.of(
                    new SettingOption(TIME_SERVER, "&7Server time", "DAYLIGHT_DETECTOR"),
                    new SettingOption(TIME_DAY, "&eDay", "SUNFLOWER"),
                    new SettingOption(TIME_NIGHT, "&9Night", "BLACK_DYE"));
            case KILL_MESSAGES -> List.of(
                    new SettingOption(KILL_ALL, "&aAll", "SKELETON_SKULL"),
                    new SettingOption(KILL_SELF, "&eOnly mine", "IRON_SWORD"),
                    new SettingOption(KILL_NONE, "&cNone", "BARRIER"));
            case HOTBAR -> List.of(
                    new SettingOption(HOTBAR_OPEN, "&aOpen panel", "ITEM_FRAME"));
            case CUSTOM -> List.of(
                    new SettingOption("disabled", "&cDisabled", "GRAY_DYE"),
                    new SettingOption("enabled", "&aEnabled", "LIME_DYE"));
        };
    }

    public String defaultOptionId() {
        return switch (this) {
            case PING -> PING_HIDDEN;
            case PRIVATE_MESSAGES -> PM_ALLOWED;
            case TIME -> TIME_SERVER;
            case KILL_MESSAGES -> KILL_ALL;
            case HOTBAR -> HOTBAR_OPEN;
            case CUSTOM -> "disabled";
        };
    }
}
