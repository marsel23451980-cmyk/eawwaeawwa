package me.pafias.pffa.cases;

import java.util.Locale;

/**
 * One possible reward inside a case: what it is ({@link Type}), which one ({@code value}) and how likely it is
 * ({@code weight}, relative to the other items of the same case).
 * <ul>
 *     <li>{@link Type#TRIM}: value = trim pattern name, e.g. {@code coast} (the player then picks the material in /trims).</li>
 *     <li>{@link Type#TAG}: value = tag id from /tags.</li>
 *     <li>{@link Type#CHATCOLOR}: value = colour name ({@code aqua}), {@code hex} or {@code format}.</li>
 *     <li>{@link Type#ANIMATION}: value = kill animation id from /animations.</li>
 * </ul>
 */
public final class CaseItem {

    public enum Type {
        TRIM("Armor trim"),
        TAG("Tag"),
        CHATCOLOR("Chat colour"),
        ANIMATION("Kill animation");

        private final String label;

        Type(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }

    private final Type type;
    private final String value;
    private int weight;

    public CaseItem(Type type, String value, int weight) {
        this.type = type;
        this.value = value.toLowerCase(Locale.ROOT);
        this.weight = Math.max(1, weight);
    }

    public Type type() {
        return type;
    }

    public String value() {
        return value;
    }

    public int weight() {
        return weight;
    }

    public void setWeight(int weight) {
        this.weight = Math.max(1, weight);
    }

    public boolean is(Type type, String value) {
        return this.type == type && this.value.equalsIgnoreCase(value);
    }

}
