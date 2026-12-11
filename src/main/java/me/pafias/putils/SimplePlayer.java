package me.pafias.putils;

import java.util.UUID;

public class SimplePlayer {

    private final UUID uniqueId;
    private final String name;

    public SimplePlayer(UUID uniqueId, String name) {
        this.uniqueId = uniqueId;
        this.name = name;
    }

    public UUID getUniqueId() {
        return uniqueId;
    }

    public String getName() {
        return name;
    }
}
