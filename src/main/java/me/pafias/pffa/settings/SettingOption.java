package me.pafias.pffa.settings;

import java.util.ArrayList;
import java.util.List;

/** One choice of a setting (e.g. "all" / "self" / "none"). */
public final class SettingOption {

    private final String id;
    private String display;
    /** Icon of the setting while this option is selected (empty = the setting's own material). */
    private String material;
    /** Console commands run when a player picks this option. {player} = the player's name. */
    private final List<String> commands = new ArrayList<>();

    public SettingOption(String id, String display, String material) {
        this.id = id;
        this.display = display;
        this.material = material == null ? "" : material;
    }

    public String getId() {
        return id;
    }

    public String getDisplay() {
        return display;
    }

    public void setDisplay(String display) {
        this.display = display;
    }

    public String getMaterial() {
        return material;
    }

    public void setMaterial(String material) {
        this.material = material == null ? "" : material;
    }

    public List<String> getCommands() {
        return commands;
    }

    public SettingOption copy() {
        final SettingOption copy = new SettingOption(id, display, material);
        copy.commands.addAll(commands);
        return copy;
    }
}
