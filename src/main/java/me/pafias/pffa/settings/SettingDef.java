package me.pafias.pffa.settings;

import java.util.ArrayList;
import java.util.List;

/** The definition of one setting (what the admin edits; loaded from / saved to settings.yml). */
public final class SettingDef {

    private final String id;
    private SettingType type;
    private boolean enabled = true;
    /** Slot in the settings menu, 1-27 (1 = top-left, 27 = bottom-right). */
    private int slot = 1;
    /** Permission needed to change this setting (empty = everyone). */
    private String permission = "";
    private String material = "PAPER";
    private String name;
    private final List<String> lore = new ArrayList<>();
    private final List<SettingOption> options = new ArrayList<>();
    private String defaultOption;

    public SettingDef(String id, SettingType type, String name) {
        this.id = id;
        this.type = type;
        this.name = name;
    }

    public String getId() {
        return id;
    }

    public SettingType getType() {
        return type;
    }

    public void setType(SettingType type) {
        this.type = type;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getSlot() {
        return slot;
    }

    public void setSlot(int slot) {
        this.slot = slot;
    }

    public String getPermission() {
        return permission;
    }

    public void setPermission(String permission) {
        this.permission = permission == null ? "" : permission;
    }

    public boolean hasPermission() {
        return !permission.isEmpty();
    }

    public String getMaterial() {
        return material;
    }

    public void setMaterial(String material) {
        this.material = material;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public List<String> getLore() {
        return lore;
    }

    public List<SettingOption> getOptions() {
        return options;
    }

    public String getDefaultOption() {
        if (defaultOption != null && getOption(defaultOption) != null)
            return defaultOption;
        return options.isEmpty() ? type.defaultOptionId() : options.get(0).getId();
    }

    public void setDefaultOption(String defaultOption) {
        this.defaultOption = defaultOption;
    }

    public SettingOption getOption(String optionId) {
        if (optionId == null) return null;
        for (final SettingOption option : options)
            if (option.getId().equalsIgnoreCase(optionId))
                return option;
        return null;
    }

    public int indexOf(String optionId) {
        for (int i = 0; i < options.size(); i++)
            if (options.get(i).getId().equalsIgnoreCase(optionId))
                return i;
        return -1;
    }
}
