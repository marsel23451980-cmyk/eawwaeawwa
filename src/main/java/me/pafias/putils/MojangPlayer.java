package me.pafias.putils;

import java.util.UUID;

public class MojangPlayer {

    private final UUID uniqueId;
    private final String name;

    public MojangPlayer(UUID uniqueId, String name) {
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
