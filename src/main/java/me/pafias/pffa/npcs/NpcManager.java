package me.pafias.pffa.npcs;

import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.User;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

public interface NpcManager {

    void createNpc(String npcName, Component npcNametag, String npcSkinPlayerName, Location location, @Nullable Kit kit);

    void removeNpc(Location location);

    /**
     * @return the ids ("names") of all NPCs managed by this manager
     */
    Collection<String> getNpcNames();

    /**
     * Moves the NPC with the given id/name to the given location. The change is saved.
     *
     * @throws IllegalArgumentException if no such NPC exists
     */
    void moveNpc(String npcName, Location location);

    /**
     * Changes the displayed nametag of an NPC. The id/name of the NPC (which links it to a kit or a spawn) is NOT changed.
     *
     * @throws IllegalArgumentException if no such NPC exists
     */
    void renameNpc(String npcName, Component newNametag);

    /**
     * Changes the color of the displayed nametag of an NPC.
     *
     * @throws IllegalArgumentException if no such NPC exists
     */
    void recolorNpc(String npcName, TextColor color);

    /**
     * Triggers the NPC interaction based on the entity clicked and the user.
     *
     * @param entity     The entity that was clicked. Nullable.
     * @param entityName The name of the entity that was clicked.
     * @param user       The user who clicked the entity.
     * @param leftClick  Whether the click was a left-click (true) or right-click (false).
     * @return True if a valid NPC was clicked, and the calling event should be canceled, false otherwise.
     */
    boolean trigger(@Nullable Entity entity, String entityName, User user, boolean leftClick);

    /**
     * Checks if the NPC exists in the registry.
     *
     * @param identifier The identifier to check for.
     * @return true if the NPC exists, false otherwise.
     */
    <T> boolean exists(T identifier);

    /**
     * Retrieves the backend-native NPC object for the given identifier (entity id or Bukkit Entity).
     *
     * @param identifier The identifier to look up the NPC by.
     * @return The NPC, or null if none is found.
     */
    <T, R> R getNpc(T identifier);

    void shutdown();

}
