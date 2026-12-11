package me.pafias.pffa.listeners.protocol;

import com.github.retrooper.packetevents.event.SimplePacketListenerAbstract;
import com.github.retrooper.packetevents.event.simple.PacketPlaySendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSoundEffect;
import me.pafias.pffa.duel.DuelManager;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/**
 * Mutes player-made sounds (footsteps, hits, bow, eating...) for players in a /ft10 duel
 * unless the sound comes from the duelists themselves.
 * <p>
 * The packet wrapper is read through reflection so that a different packetevents version
 * can never break the plugin: if anything looks unexpected the listener simply does nothing.
 */
public class DuelSoundListener extends SimplePacketListenerAbstract {

    private static final double ALLOWED_DISTANCE_SQUARED = 3.5 * 3.5;

    private final DuelManager duelManager;
    private boolean broken = false;

    public DuelSoundListener(DuelManager duelManager) {
        this.duelManager = duelManager;
    }

    @Override
    public void onPacketPlaySend(PacketPlaySendEvent event) {
        if (broken) return;
        if (!event.getPacketType().equals(PacketType.Play.Server.SOUND_EFFECT)) return;
        if (event.getUser() == null || event.getUser().getUUID() == null) return;
        final Player player = Bukkit.getPlayer(event.getUser().getUUID());
        if (player == null || !duelManager.isInDuel(player)) return;
        final Player opponent = duelManager.getOpponent(player);
        if (opponent == null) return;

        try {
            final WrapperPlayServerSoundEffect packet = new WrapperPlayServerSoundEffect(event);

            final Object category = invoke(packet, "getSoundCategory");
            if (category == null || !category.toString().toUpperCase().contains("PLAYER")) return;

            final Object position = invoke(packet, "getEffectPosition");
            if (position == null) return;
            final double rx = number(position, "getX");
            final double ry = number(position, "getY");
            final double rz = number(position, "getZ");

            // Depending on the version the position is either in blocks or in 1/8 blocks.
            // The right interpretation is the one that puts a player sound closest to the listener.
            final Location loc = player.getLocation();
            final double plain = square(rx - loc.getX()) + square(ry - loc.getY()) + square(rz - loc.getZ());
            final double scaled = square(rx / 8.0 - loc.getX()) + square(ry / 8.0 - loc.getY()) + square(rz / 8.0 - loc.getZ());
            final double div = scaled < plain ? 8.0 : 1.0;
            final double x = rx / div, y = ry / div, z = rz / div;

            if (distanceSquared(x, y, z, player.getLocation()) <= ALLOWED_DISTANCE_SQUARED) return;
            if (distanceSquared(x, y, z, opponent.getLocation()) <= ALLOWED_DISTANCE_SQUARED) return;
            event.setCancelled(true);
        } catch (Throwable t) {
            broken = true; // unsupported packetevents version, stop trying
        }
    }

    private static double square(double d) {
        return d * d;
    }

    private static double distanceSquared(double x, double y, double z, Location l) {
        return square(x - l.getX()) + square(y - l.getY()) + square(z - l.getZ());
    }

    private static Object invoke(Object target, String name) throws Exception {
        final Method method = target.getClass().getMethod(name);
        return method.invoke(target);
    }

    private static double number(Object target, String name) throws Exception {
        return ((Number) invoke(target, name)).doubleValue();
    }

}
