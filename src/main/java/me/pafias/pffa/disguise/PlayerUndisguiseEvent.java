package me.pafias.pffa.disguise;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Fired (main thread) after a player's disguise was turned off with /undisguise.
 */
public class PlayerUndisguiseEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final DisguiseManager.Disguise previous;

    public PlayerUndisguiseEvent(Player player, DisguiseManager.Disguise previous) {
        this.player = player;
        this.previous = previous;
    }

    public Player getPlayer() {
        return player;
    }

    /** The disguise the player had until now. */
    public DisguiseManager.Disguise getPrevious() {
        return previous;
    }

    @Override
    public @NotNull HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }

}
