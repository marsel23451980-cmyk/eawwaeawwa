package me.pafias.pffa.npcs.citizens;

import me.pafias.pffa.events.FFAPlayerSpawnedEvent;
import me.pafias.pffa.events.FFAPlayerSpawnEvent;
import me.pafias.pffa.npcs.NpcManager;
import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.Spawn;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.services.GuiManager;
import me.pafias.pffa.services.KitManager;
import me.pafias.pffa.services.SpawnManager;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import net.citizensnpcs.Citizens;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.event.DespawnReason;
import net.citizensnpcs.api.event.SpawnReason;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCDataStore;
import net.citizensnpcs.api.npc.NPCRegistry;
import net.citizensnpcs.api.npc.SimpleNPCDataStore;
import net.citizensnpcs.api.trait.trait.Equipment;
import net.citizensnpcs.api.util.YamlStorage;
import net.citizensnpcs.trait.CurrentLocation;
import net.citizensnpcs.trait.HologramTrait;
import net.citizensnpcs.trait.SkinTrait;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class CitizensNpcManager implements NpcManager {

    private final KitManager kitManager;
    private final SpawnManager spawnManager;
    private final GuiManager guiManager;

    public CitizensNpcManager(pFFA plugin, KitManager kitManager, SpawnManager spawnManager, GuiManager guiManager) {
        this.kitManager = kitManager;
        this.spawnManager = spawnManager;
        this.guiManager = guiManager;

        final Citizens citizens = (Citizens) CitizensAPI.getPlugin();
        npcDataStore = SimpleNPCDataStore.create(new YamlStorage(new File(plugin.getDataFolder(), "npcs-citizens.yml")));
        npcDataStore.reloadFromSource();
        npcRegistry = citizens.getNamedNPCRegistry("pffa");
        if (npcRegistry == null)
            npcRegistry = citizens.createNamedNPCRegistry("pffa", npcDataStore);
        npcDataStore.loadInto(npcRegistry);
        Tasks.runLaterSync(40, () -> {
            npcRegistry.forEach(npc -> {
                if (!npc.isSpawned() && npc.getStoredLocation() != null && npc.getStoredLocation().getWorld() != null) {
                    npc.spawn(npc.getStoredLocation());
                    plugin.getLogger().info("Spawned NPC " + npc.getName() + " at " + npc.getStoredLocation());
                }
            });
        });

        plugin.getServer().getPluginManager().registerEvents(new CitizensNpcListener(plugin, this), plugin);
    }

    private NPCRegistry npcRegistry;
    private NPCDataStore npcDataStore;

    @Override
    public void createNpc(String npcName, Component npcNametag, String npcSkinPlayerName, Location location, @Nullable Kit kit) {
        if (npcName == null || npcName.isEmpty())
            throw new IllegalArgumentException("NPC name cannot be null or empty.");
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Location cannot be null or in an invalid world.");
        final NPC npc = npcRegistry.createNPC(EntityType.PLAYER, npcName);
        npc.getOrAddTrait(HologramTrait.class).addLine(CC.serializeHex(npcNametag));
        npc.spawn(location, SpawnReason.CREATE);
        final CurrentLocation currentLocation = npc.getOrAddTrait(CurrentLocation.class);
        currentLocation.setLocation(location);
        if (kit != null) {
            Equipment equipment = npc.getOrAddTrait(Equipment.class);
            equipment.set(Equipment.EquipmentSlot.HELMET, kit.getArmor()[0]);
            equipment.set(Equipment.EquipmentSlot.CHESTPLATE, kit.getArmor()[1]);
            equipment.set(Equipment.EquipmentSlot.LEGGINGS, kit.getArmor()[2]);
            equipment.set(Equipment.EquipmentSlot.BOOTS, kit.getArmor()[3]);
        }
        final SkinTrait skinTrait = npc.getOrAddTrait(SkinTrait.class);
        skinTrait.setSkinName(npcSkinPlayerName);
        npcRegistry.saveToStore();
    }

    public void removeNpc(Location location) {
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Location cannot be null or in an invalid world.");
        final Entity entity = location.getWorld().getNearbyEntities(location, 2, 2, 2).stream()
                .filter(e -> e.hasMetadata("NPC"))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No NPC found at the specified location."));
        final NPC npc = npcRegistry.getNPC(entity);
        if (npc == null)
            throw new IllegalArgumentException("Entity is not a registered NPC.");
        npc.destroy();
        npcRegistry.saveToStore();
    }

    // ------------------------------------------------------------------ edit existing NPCs

    private NPC findNpc(String npcName) {
        if (npcName != null)
            for (final NPC npc : npcRegistry)
                if (npcName.equalsIgnoreCase(npc.getName()))
                    return npc;
        throw new IllegalArgumentException("No NPC named '" + npcName + "' found.");
    }

    @Override
    public Collection<String> getNpcNames() {
        final List<String> names = new ArrayList<>();
        for (final NPC npc : npcRegistry)
            names.add(npc.getName());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    @Override
    public void moveNpc(String npcName, Location location) {
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Location cannot be null or in an invalid world.");
        final NPC npc = findNpc(npcName);
        if (npc.isSpawned())
            npc.teleport(location, org.bukkit.event.player.PlayerTeleportEvent.TeleportCause.PLUGIN);
        else
            npc.spawn(location);
        npc.getOrAddTrait(CurrentLocation.class).setLocation(location);
        npcRegistry.saveToStore();
    }

    @Override
    public void renameNpc(String npcName, Component newNametag) {
        final NPC npc = findNpc(npcName);
        final HologramTrait hologram = npc.getOrAddTrait(HologramTrait.class);
        hologram.clear();
        hologram.addLine(CC.serializeHex(newNametag));
        npcRegistry.saveToStore();
    }

    @Override
    public void recolorNpc(String npcName, TextColor color) {
        final NPC npc = findNpc(npcName);
        final HologramTrait hologram = npc.getOrAddTrait(HologramTrait.class);
        final List<String> lines = new ArrayList<>(hologram.getLines());
        if (lines.isEmpty())
            throw new IllegalArgumentException("This NPC has no nametag to color.");
        // only the first (nametag) line is colored
        final Component old = CC.aHex(lines.get(0));
        final boolean bold = lines.get(0).toLowerCase().contains("&l");
        Component colored = Component.text(PlainTextComponentSerializer.plainText().serialize(old))
                .color(color)
                .decoration(TextDecoration.ITALIC, false);
        if (bold)
            colored = colored.decoration(TextDecoration.BOLD, true);
        renameNpc(npcName, colored);
    }

    /** Outside of the ffa worlds: only reacts to portal NPCs. */
    public boolean triggerPortalOnly(Entity entity, User user) {
        if (entity == null || !entity.hasMetadata("NPC")) return false;
        final NPC npc = npcRegistry.getNPC(entity);
        if (npc == null || npc.getName() == null) return false;
        final me.pafias.pffa.portals.PortalManager portals = pFFA.get().getSM().getPortalManager();
        if (portals == null || !portals.isPortal(npc.getName())) return false;
        portals.use(user.getPlayer(), npc.getName());
        return true;
    }

    @Override
    public boolean trigger(@Nullable Entity entity, String entityName, User user, boolean leftClick) {
        assert entity != null;
        if (!entity.hasMetadata("NPC")) return false;
        final NPC npc = npcRegistry.getNPC(entity);
        if (npc == null) return false;
        final me.pafias.pffa.portals.PortalManager portals = pFFA.get().getSM().getPortalManager();
        if (portals != null && npc.getName() != null && portals.isPortal(npc.getName())) { // portal npc
            portals.use(user.getPlayer(), npc.getName());
            return true;
        }
        if (npc.getName() != null || (entity.isCustomNameVisible() && entity.getCustomName() != null)) {
            Kit kit = kitManager.getKit(npc.getName());
            if (kit != null) { // Clicked on Kit npc
                if (user.isInDuel()) {
                    user.getPlayer().sendMessage(me.pafias.putils.CC.t("&cYou cannot do that during a duel."));
                    return true;
                }
                if (kit.hasPermission() && !user.getPlayer().hasPermission(kit.getPermission())) {
                    user.getPlayer().sendMessage(me.pafias.putils.CC.t("&cYou don't have permission to use this kit!"));
                    return true;
                }
                if (!leftClick) {
                    guiManager.openSpawnGui(user, kit);
                    user.setLastKit(kit);
                } else {
                    Spawn spawn = spawnManager.getDefaultSpawn();

                    final FFAPlayerSpawnEvent event = new FFAPlayerSpawnEvent(user.getPlayer(), spawn, kit);
                    Bukkit.getPluginManager().callEvent(event);
                    if (event.isCancelled())
                        return false;
                    spawn = event.getSpawn();
                    kit = event.getKit();
                    if (spawn != null) {
                        event.getSpawn().teleport(user.getPlayer());
                        user.setLastSpawn(spawn);
                    }
                    if (kit != null) {
                        kit.give(user.getPlayer());
                        user.setLastKit(kit);
                    }
                    user.heal(false);
                    Tasks.runLaterSync(1, () -> user.getPlayer().closeInventory());
                    Bukkit.getPluginManager().callEvent(new FFAPlayerSpawnedEvent(user.getPlayer(), spawn, kit));
                }
                return true;
            }
            Spawn spawn = spawnManager.getSpawn(npc.getName());
            if (spawn != null) { // Clicked on Spawn npc
                if (user.isInDuel()) {
                    user.getPlayer().sendMessage(me.pafias.putils.CC.t("&cYou cannot do that during a duel."));
                    return true;
                }
                if (spawn.hasPermission() && !user.getPlayer().hasPermission(spawn.getPermission())) {
                    user.getPlayer().sendMessage(me.pafias.putils.CC.t("&cYou don't have permission to use this spawn!"));
                    return true;
                }
                if (!leftClick) {
                    guiManager.openKitGui(user, spawn);
                    user.setLastSpawn(spawn);
                } else {
                    Kit k = kitManager.getDefaultKit();

                    final FFAPlayerSpawnEvent event = new FFAPlayerSpawnEvent(user.getPlayer(), spawn, k);
                    Bukkit.getPluginManager().callEvent(event);
                    if (event.isCancelled())
                        return false;
                    spawn = event.getSpawn();
                    k = event.getKit();
                    if (spawn != null) {
                        event.getSpawn().teleport(user.getPlayer());
                        user.setLastSpawn(spawn);
                    }
                    if (k != null) {
                        k.give(user.getPlayer());
                        user.setLastKit(k);
                    }
                    user.heal(false);
                    Tasks.runLaterSync(1, () -> user.getPlayer().closeInventory());
                    Bukkit.getPluginManager().callEvent(new FFAPlayerSpawnedEvent(user.getPlayer(), spawn, k));
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public <T> boolean exists(T identifier) {
        if (identifier instanceof NPC var)
            return var.getOwningRegistry().equals(npcRegistry);
        else if (identifier instanceof Entity entity) {
            final NPC npcEntity = npcRegistry.getNPC(entity);
            return npcEntity != null && npcEntity.getOwningRegistry().equals(npcRegistry);
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T, R> R getNpc(T identifier) {
        if (identifier instanceof Entity entity)
            return (R) npcRegistry.getNPC(entity);
        return null;
    }

    @Override
    public void shutdown() {
        npcRegistry.despawnNPCs(DespawnReason.RELOAD);
    }

}
