package me.pafias.pffa.guilds;

/**
 * Role of a player inside a guild.
 */
public enum GuildRole {

    LEADER(3, "&6Leader"),
    OFFICER(2, "&eOfficer"),
    MEMBER(1, "&7Member");

    private final int level;
    private final String display;

    GuildRole(int level, String display) {
        this.level = level;
        this.display = display;
    }

    public int getLevel() {
        return level;
    }

    /**
     * @return the role name with &amp; colour codes
     */
    public String getDisplay() {
        return display;
    }

    public boolean atLeast(GuildRole other) {
        return level >= other.level;
    }

    public static GuildRole parse(String value) {
        if (value == null) return MEMBER;
        try {
            return valueOf(value.toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return MEMBER;
        }
    }

}
