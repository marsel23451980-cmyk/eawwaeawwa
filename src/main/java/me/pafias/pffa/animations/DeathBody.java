package me.pafias.pffa.animations;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.entity.data.EntityData;
import com.github.retrooper.packetevents.protocol.entity.data.EntityDataTypes;
import com.github.retrooper.packetevents.protocol.entity.type.EntityTypes;
import com.github.retrooper.packetevents.protocol.player.Equipment;
import com.github.retrooper.packetevents.protocol.player.EquipmentSlot;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.util.Vector3d;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerDestroyEntities;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityEquipment;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityHeadLook;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityMetadata;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerEntityStatus;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerSpawnEntity;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import io.github.retrooper.packetevents.util.SpigotReflectionUtil;
import me.pafias.pffa.pFFA;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * THE default kill animation (the one from the video): the victim's body falls over and lies on the ground
 * with the vanilla death sound, a few seconds, then it disappears.
 * <p>
 * It is a packet-only "corpse" (a fake player entity with the victim's skin, name and armor and a health of 0, which
 * is exactly what makes the client draw the vanilla death pose), so it also works while the real victim is in
 * spectator mode (/ft3 ... duels) or has already respawned. Nothing is spawned on the server.
 * Needs PacketEvents (1.20.2+); without it {@link #spawn} simply returns false.
 */
public final class DeathBody {

    private DeathBody() {
    }

    /** Everybody in the victim's world within {@code radius} blocks of {@code at}, except the victim. */
    public static List<Player> nearby(Player victim, Location at, double radius) {
        final List<Player> list = new ArrayList<>();
        if (at.getWorld() == null) return list;
        final double r2 = radius * radius;
        for (Player p : at.getWorld().getPlayers())
            if (!p.equals(victim) && p.getLocation().distanceSquared(at) <= r2)
                list.add(p);
        return list;
    }

    /**
     * @param viewers  who sees the body (the victim should NOT be in it)
     * @param lifetime how long the body stays, in ticks
     * @param sound    whether the viewers hear the death sound (turn off when the victim really died: vanilla plays it)
     * @return false when nothing could be shown (no PacketEvents / old server / nobody to show it to)
     */
    public static boolean spawn(pFFA plugin, Player victim, Location at, Collection<Player> viewers, int lifetime, boolean sound) {
        try {
            if (viewers.isEmpty() || at.getWorld() == null) return false;
            if (!Bukkit.getPluginManager().isPluginEnabled("packetevents")) return false;
            final ServerVersion version = PacketEvents.getAPI().getServerManager().getVersion();
            if (!version.isNewerThanOrEquals(ServerVersion.V_1_20_2)) return false;
            // index of the "skin layers" byte: 17 up to 1.21.8, 16 from 1.21.9 (same as the NPC handlers)
            final int skinIndex = version.isNewerThanOrEquals(ServerVersion.V_1_21_9) ? 16 : 17;

            final UUID uuid = UUID.randomUUID();
            final int entityId = SpigotReflectionUtil.generateEntityId();
            // A disguised player leaves a body with the fake nickname and skin
            final me.pafias.pffa.disguise.DisguiseManager.Disguise disguise = me.pafias.pffa.disguise.DisguiseManager.disguiseOf(victim);
            final List<TextureProperty> textures = disguise != null ? disguise.textures() : victim.getPlayerProfile().getProperties().stream()
                    .map(property -> new TextureProperty(property.getName(), property.getValue(), property.getSignature()))
                    .toList();
            final UserProfile profile = new UserProfile(uuid, disguise != null ? disguise.fakeName() : victim.getName(), textures);

            final WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                    profile, false, 1, GameMode.SURVIVAL, null, null);

            final List<Equipment> equipment = new ArrayList<>();
            addEquipment(equipment, EquipmentSlot.MAIN_HAND, victim.getInventory().getItemInMainHand());
            addEquipment(equipment, EquipmentSlot.HELMET, victim.getInventory().getHelmet());
            addEquipment(equipment, EquipmentSlot.CHEST_PLATE, victim.getInventory().getChestplate());
            addEquipment(equipment, EquipmentSlot.LEGGINGS, victim.getInventory().getLeggings());
            addEquipment(equipment, EquipmentSlot.BOOTS, victim.getInventory().getBoots());

            final List<Player> shown = new ArrayList<>();
            for (Player viewer : viewers) {
                if (viewer == null || !viewer.isOnline() || viewer.equals(victim)) continue;
                final var pm = PacketEvents.getAPI().getPlayerManager();
                pm.sendPacket(viewer, new WrapperPlayServerPlayerInfoUpdate(
                        EnumSet.of(WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                                WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED),
                        info, info));
                pm.sendPacket(viewer, new WrapperPlayServerSpawnEntity(
                        entityId,
                        Optional.of(uuid),
                        EntityTypes.PLAYER,
                        new Vector3d(at.getX(), at.getY(), at.getZ()),
                        0f,
                        at.getYaw(),
                        at.getYaw(),
                        0,
                        Optional.of(new Vector3d())));
                pm.sendPacket(viewer, new WrapperPlayServerEntityHeadLook(entityId, at.getYaw()));
                pm.sendPacket(viewer, new WrapperPlayServerEntityMetadata(
                        entityId,
                        List.of(
                                new EntityData<>(skinIndex, EntityDataTypes.BYTE, (byte) 0x7F), // all skin layers
                                new EntityData<>(9, EntityDataTypes.FLOAT, 0.0f)                 // health 0 = death pose
                        )));
                if (!equipment.isEmpty())
                    pm.sendPacket(viewer, new WrapperPlayServerEntityEquipment(entityId, equipment));
                if (sound)
                    pm.sendPacket(viewer, new WrapperPlayServerEntityStatus(entityId, 3)); // vanilla death sound
                pm.sendPacket(viewer, new WrapperPlayServerPlayerInfoRemove(uuid)); // the entity stays, the tab entry goes
                shown.add(viewer);
            }
            if (shown.isEmpty()) return false;

            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                for (Player viewer : shown)
                    if (viewer.isOnline())
                        PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, new WrapperPlayServerDestroyEntities(entityId));
            }, Math.max(1, lifetime));
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().warning("[Animations] Could not show the death animation: " + ex);
            return false;
        }
    }

    private static void addEquipment(List<Equipment> list, EquipmentSlot slot, ItemStack item) {
        if (item == null || item.getType().isAir()) return;
        list.add(new Equipment(slot, SpigotConversionUtil.fromBukkitItemStack(item)));
    }

}
