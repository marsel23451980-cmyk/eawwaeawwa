package me.pafias.pffa.disguise;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired (main thread) after a player got a new disguise (also when they change from one to another).
 */
public class PlayerDisguiseEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final DisguiseManager.Disguise disguise;

    public PlayerDisguiseEvent(Player player, DisguiseManager.Disguise disguise) {
        this.player = player;
        this.disguise = disguise;
    }

    public Player getPlayer() {
        return player;
    }

    public DisguiseManager.Disguise getDisguise() {
        return disguise;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

}
