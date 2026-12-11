package me.pafias.putils.builders;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import org.bukkit.Bukkit;

import java.util.Collection;
import java.util.UUID;

public class PlayerProfileBuilder {

    private UUID uuid;
    private String name;
    private boolean fetchProperties;
    private Collection<ProfileProperty> properties;

    public PlayerProfileBuilder setUuid(UUID uuid) {
        this.uuid = uuid;
        return this;
    }

    public PlayerProfileBuilder setName(String name) {
        this.name = name;
        return this;
    }

    public PlayerProfileBuilder setFetchProperties(boolean fetchProperties) {
        this.fetchProperties = fetchProperties;
        return this;
    }

    public PlayerProfileBuilder setProperties(Collection<ProfileProperty> properties) {
        this.properties = properties;
        return this;
    }

    public PlayerProfile build() {
        final PlayerProfile profile = Bukkit.createProfile(uuid, name);
        if (fetchProperties) {
            profile.complete(true);
        }
        if (properties != null && !properties.isEmpty()) {
            profile.setProperties(properties);
        }
        return profile;
    }
}
