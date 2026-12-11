package me.pafias.pffa.settings;

import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Shows "Ping: &lt;ms&gt;" ABOVE the nickname of every player, only for the viewers that turned it on.
 * <p>
 * It is a text display that rides on the player (one per player, invisible by default) and is shown only to the
 * viewers who enabled the setting. No scoreboard is used, so it never collides with the HP under the nametag that
 * the TAB plugin puts in the BELOW_NAME slot.
 * <p>
 * "Ping:" is gray, the number is green (1-50), yellow (51-100) or red (101 and more).
 */
public class PingDisplay {

    /** How high above the player's head the text floats (blocks). Raise it if it overlaps the nickname. */
    private static final float HEIGHT_OFFSET = 0.95f;

    private static final TextColor LABEL = NamedTextColor.GRAY;
    private static final TextColor GOOD = NamedTextColor.GREEN;
    private static final TextColor MEDIUM = NamedTextColor.YELLOW;
    private static final TextColor BAD = NamedTextColor.RED;

    private final Set<UUID> viewers = new HashSet<>();
    private final Map<UUID, TextDisplay> displays = new HashMap<>();

    public boolean isEnabled(Player viewer) {
        return viewers.contains(viewer.getUniqueId());
    }

    public void enable(Player viewer) {
        if (!viewers.add(viewer.getUniqueId())) return;
        updateAll();
    }

    public void disable(Player viewer) {
        if (!viewers.remove(viewer.getUniqueId())) return;
        if (viewers.isEmpty()) {
            removeAllDisplays();
            return;
        }
        for (final TextDisplay display : displays.values())
            viewer.hideEntity(pFFA.get(), display);
    }

    /** Forget a player that left (as a viewer and as somebody who is looked at). */
    public void forget(Player player) {
        viewers.remove(player.getUniqueId());
        remove(player.getUniqueId());
        if (viewers.isEmpty()) removeAllDisplays();
    }

    public void disableAll() {
        viewers.clear();
        removeAllDisplays();
    }

    /** Called right before a player is teleported: a teleport would eject the display anyway. */
    public void detach(Player target) {
        remove(target.getUniqueId());
    }

    /** Refreshes the text and the visibility for everybody (called every second). */
    public void updateAll() {
        if (viewers.isEmpty()) {
            removeAllDisplays();
            return;
        }
        final Set<UUID> online = new HashSet<>();
        for (final Player target : Bukkit.getOnlinePlayers()) {
            if (target.hasMetadata("NPC")) continue;
            online.add(target.getUniqueId());
            update(target);
        }
        for (final UUID uuid : new HashSet<>(displays.keySet()))
            if (!online.contains(uuid)) remove(uuid);
    }

    /** Refreshes the display of one player (e.g. a tick after he teleported). */
    public void update(Player target) {
        if (viewers.isEmpty()) return;
        final GameMode mode = target.getGameMode();
        if (!target.isOnline() || target.isDead() || mode == GameMode.SPECTATOR) {
            remove(target.getUniqueId());
            return;
        }
        TextDisplay display = displays.get(target.getUniqueId());
        if (display == null || !display.isValid()
                || !display.getWorld().equals(target.getWorld()) || !target.equals(display.getVehicle())) {
            remove(target.getUniqueId());
            display = create(target);
            if (display == null) return;
            displays.put(target.getUniqueId(), display);
        }
        display.text(text(target.getPing()));

        for (final UUID viewerId : viewers) {
            final Player viewer = Bukkit.getPlayer(viewerId);
            if (viewer == null) continue;
            final boolean visible = !viewer.equals(target) && viewer.canSee(target);
            if (visible) viewer.showEntity(pFFA.get(), display);
            else viewer.hideEntity(pFFA.get(), display);
        }
    }

    /** "Ping: " in gray, the number in green / yellow / red. */
    private static Component text(int ping) {
        final int value = Math.max(0, ping);
        final TextColor color = value <= 50 ? GOOD : value <= 100 ? MEDIUM : BAD;
        return Component.text("Ping: ", LABEL).append(Component.text(String.valueOf(value), color));
    }

    private TextDisplay create(Player target) {
        final TextDisplay display = target.getWorld().spawn(target.getLocation(), TextDisplay.class, d -> {
            d.setVisibleByDefault(false); // only the viewers that enabled the setting see it
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            d.setShadowed(true);
            d.setSeeThrough(false);
            d.setViewRange(0.5f);
            d.setTransformation(new Transformation(new Vector3f(0f, HEIGHT_OFFSET, 0f), new AxisAngle4f(),
                    new Vector3f(1f, 1f, 1f), new AxisAngle4f()));
            d.text(Component.text("Ping: ", LABEL));
        });
        if (!target.addPassenger(display)) {
            display.remove();
            return null;
        }
        return display;
    }

    private void remove(UUID uuid) {
        final TextDisplay display = displays.remove(uuid);
        if (display == null) return;
        display.remove();
    }

    private void removeAllDisplays() {
        for (final TextDisplay display : displays.values())
            display.remove();
        displays.clear();
    }
}
