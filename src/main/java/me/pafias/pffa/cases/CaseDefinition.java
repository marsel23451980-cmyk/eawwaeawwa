package me.pafias.pffa.cases;

import org.bukkit.Material;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A configurable case: id, name, icon, description and the list of rewards that can drop out of it.
 */
public final class CaseDefinition {

    private final String id;
    private String display;
    private Material icon = Material.CHEST;
    private String description = "";
    private boolean avoidDuplicates = true;
    private final List<CaseItem> items = new ArrayList<>();

    public CaseDefinition(String id, String display) {
        this.id = id.toLowerCase(Locale.ROOT);
        this.display = display;
    }

    public String id() {
        return id;
    }

    /** Name with &amp;-codes (and &amp;#RRGGBB). */
    public String display() {
        return display;
    }

    public void setDisplay(String display) {
        this.display = display;
    }

    public Material icon() {
        return icon;
    }

    public void setIcon(Material icon) {
        this.icon = icon;
    }

    public String description() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    /** The description split into menu lines; a '|' starts a new line. */
    public List<String> descriptionLines() {
        final List<String> lines = new ArrayList<>();
        if (description.isBlank()) return lines;
        for (String part : description.split("\\|")) {
            final String trimmed = part.trim();
            if (!trimmed.isEmpty()) lines.add(trimmed);
        }
        return lines;
    }

    /**
     * When true, a player never gets something he already owns. If he owns everything in the case, it can not be
     * opened (and is not used up).
     */
    public boolean avoidDuplicates() {
        return avoidDuplicates;
    }

    public void setAvoidDuplicates(boolean avoidDuplicates) {
        this.avoidDuplicates = avoidDuplicates;
    }

    /** The live list: changes have to be followed by {@link CaseManager#saveCases()}. */
    public List<CaseItem> items() {
        return items;
    }

    public CaseItem find(CaseItem.Type type, String value) {
        for (CaseItem item : items)
            if (item.is(type, value)) return item;
        return null;
    }

    public boolean removeItem(CaseItem.Type type, String value) {
        return items.removeIf(item -> item.is(type, value));
    }

    public int count(CaseItem.Type type) {
        int n = 0;
        for (CaseItem item : items)
            if (item.type() == type) n++;
        return n;
    }

}
