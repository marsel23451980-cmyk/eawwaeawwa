package me.pafias.pffa.guilds;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A guild (clan). Persisted by the {@link GuildManager} in {@code guilds.yml}.
 */
public class Guild {

    private final String id; // lowercase name, unique
    private String name;
    private String tag;
    private String color; // legacy colour char, e.g. "b"
    private String description = "";
    private final long createdAt;
    private volatile int kills;
    private volatile int deaths;

    private final Map<UUID, GuildRole> members = new ConcurrentHashMap<>();
    private final Map<UUID, String> names = new ConcurrentHashMap<>();

    public Guild(String name, String tag, String color, long createdAt) {
        this.id = name.toLowerCase(java.util.Locale.ROOT);
        this.name = name;
        this.tag = tag;
        this.color = color;
        this.createdAt = createdAt;
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTag() {
        return tag;
    }

    public String getColor() {
        return color;
    }

    public void setColor(String color) {
        this.color = color;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description == null ? "" : description;
    }

    public long getCreatedAt() {
        return createdAt;
    }

    public int getKills() {
        return kills;
    }

    public void setKills(int kills) {
        this.kills = kills;
    }

    public int getDeaths() {
        return deaths;
    }

    public void setDeaths(int deaths) {
        this.deaths = deaths;
    }

    public double getKdr() {
        return kills / (double) (deaths == 0 ? 1 : deaths);
    }

    public Map<UUID, GuildRole> getMembers() {
        return members;
    }

    public Map<UUID, String> getNames() {
        return names;
    }

    public int size() {
        return members.size();
    }

    public boolean isMember(UUID uuid) {
        return members.containsKey(uuid);
    }

    @Nullable
    public GuildRole getRole(UUID uuid) {
        return members.get(uuid);
    }

    @Nullable
    public UUID getLeader() {
        for (Map.Entry<UUID, GuildRole> entry : members.entrySet())
            if (entry.getValue() == GuildRole.LEADER)
                return entry.getKey();
        return null;
    }

    public String getMemberName(UUID uuid) {
        final String stored = names.get(uuid);
        // A disguised member is listed under the fake nickname
        final String disguised = me.pafias.pffa.disguise.DisguiseManager.nameOf(uuid, null);
        if (disguised != null) return disguised;
        if (stored != null) return stored;
        final String fromServer = org.bukkit.Bukkit.getOfflinePlayer(uuid).getName();
        return fromServer != null ? fromServer : "unknown";
    }

    /**
     * Finds a member of this guild by (case-insensitive) name, online or not.
     */
    @Nullable
    public UUID findMember(String memberName) {
        for (UUID uuid : members.keySet())
            if (getMemberName(uuid).equalsIgnoreCase(memberName) || (names.get(uuid) != null && names.get(uuid).equalsIgnoreCase(memberName)))
                return uuid;
        return null;
    }

}
