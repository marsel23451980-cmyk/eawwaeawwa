package me.pafias.pffa.npcs.local;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import lombok.Getter;
import me.pafias.pffa.events.FFAPlayerSpawnEvent;
import me.pafias.pffa.events.FFAPlayerSpawnedEvent;
import me.pafias.pffa.npcs.NpcManager;
import me.pafias.pffa.npcs.local.packets.*;
import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.Spawn;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.services.GuiManager;
import me.pafias.pffa.services.KitManager;
import me.pafias.pffa.services.SpawnManager;
import me.pafias.putils.BukkitPlayerManager;
import me.pafias.putils.CC;
import me.pafias.putils.Tasks;
import me.pafias.putils.builders.PlayerProfileBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class LocalNpcManager implements NpcManager {

    private final pFFA plugin;
    private final KitManager kitManager;
    private final SpawnManager spawnManager;
    private final GuiManager guiManager;

    private LocalNpcListener listener;
    private VisibilityTask visibilityTask;
    private PacketHandler packetHandler;

    private final ExecutorService executor;

    public LocalNpcManager(pFFA plugin, KitManager kitManager, SpawnManager spawnManager, GuiManager guiManager) throws Exception {
        this.plugin = plugin;
        this.kitManager = kitManager;
        this.spawnManager = spawnManager;
        this.guiManager = guiManager;

        this.executor = Executors.newFixedThreadPool(2, new ThreadFactoryBuilder().setNameFormat("pFFA-LocalNpcManager-%d").build());

        final ServerVersion version = PacketEvents.getAPI().getServerManager().getVersion();
        if (version.isOlderThan(ServerVersion.V_1_17))
            throw new IllegalStateException("Failed to load Local NPC Manager: The server version is older than 1.17");
        else if (version.isOlderThan(ServerVersion.V_1_19_3))
            packetHandler = new PacketHandler1_17(); // 1.17 - 1.19.3
        else if (version.isOlderThan(ServerVersion.V_1_20_2))
            packetHandler = new PacketHandler1_19_3(); // 1.19.3 - 1.20.2
        else if (version.isOlderThan(ServerVersion.V_1_21_3))
            packetHandler = new PacketHandler1_20_2(); // 1.20.2 - 1.21.3
        else if (version.isOlderThan(ServerVersion.V_1_21_9))
            packetHandler = new PacketHandler1_21_3(); // 1.21.3 - 1.21.9
        else
            packetHandler = new PacketHandler1_21_9(); // 1.21.9 - latest

        file = new File(plugin.getDataFolder(), "npcs.yml");
        if (!file.exists()) file.createNewFile();
        config = YamlConfiguration.loadConfiguration(file);

        // Spawn stored npcs. An npc whose world is not loaded yet (Multiverse & co. load worlds after the plugins) is
        // kept back and spawned as soon as that world loads, instead of breaking the whole file.
        boolean migrated = false;
        for (final String key : new ArrayList<>(config.getKeys(false)))
            migrated |= loadStored(key);
        if (migrated) saveConfig();
        worldListener = new Listener() {
            @EventHandler
            public void onWorldLoad(WorldLoadEvent event) {
                if (pendingKeys.isEmpty()) return;
                Tasks.runLaterSync(1L, () -> {
                    boolean changed = false;
                    for (final String key : new ArrayList<>(pendingKeys))
                        changed |= loadStored(key);
                    if (changed) saveConfig();
                });
            }
        };
        plugin.getServer().getPluginManager().registerEvents(worldListener, plugin);

        listener = new LocalNpcListener(plugin, this);
        PacketEvents.getAPI().getEventManager().registerListener(listener);
        plugin.getServer().getPluginManager().registerEvents(listener, plugin);

        visibilityTask = new VisibilityTask(this);
        visibilityTask.runTaskTimerAsynchronously(plugin, 60, 3);
    }

    private final File file;
    private final FileConfiguration config;
    private final Set<String> pendingKeys = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private Listener worldListener;

    /**
     * Loads one stored npc.
     *
     * @return true when the stored entry was converted to the new location format (the file must be saved)
     */
    private boolean loadStored(String key) {
        try {
            final UUID uuid = UUID.fromString(key);
            final Location location = readLocation(key);
            if (location == null || location.getWorld() == null) {
                if (pendingKeys.add(key))
                    plugin.getLogger().info("NPC " + key + ": its world is not loaded yet, it is spawned when the world loads.");
                return false;
            }
            pendingKeys.remove(key);
            final boolean legacy = !config.isConfigurationSection(key + ".loc");
            final String name = config.getString(key + ".name");
            final Set<ProfileProperty> properties = new HashSet<>();
            if (config.isConfigurationSection(key + ".properties")) {
                for (String propertyKey : config.getConfigurationSection(key + ".properties").getKeys(false)) {
                    final String value = config.getString(key + ".properties." + propertyKey + ".value");
                    if (value == null) continue;
                    final String signature = config.getString(key + ".properties." + propertyKey + ".signature");
                    properties.add(new ProfileProperty(propertyKey, value, signature));
                }
            }
            final Component nametag = CC.aHex(config.getString(key + ".nametag"));
            final String kitName = config.getString(key + ".kit");
            final Kit kit = kitName != null ? kitManager.getKit(kitName) : null;
            createNpc(uuid, name, properties, nametag, location, kit, false);
            plugin.getLogger().info("Spawned NPC " + uuid + " " + name + " at " + location);
            if (legacy) { // a Location object in the file breaks the whole file when its world is missing: store plain values
                writeLocation(key, location);
                return true;
            }
        } catch (Exception ex) {
            plugin.getLogger().warning("Failed to load NPC with key: " + key + ". " + ex.getMessage());
        }
        return false;
    }

    /** @return the stored location, or null when its world is not loaded. Reads the old format too. */
    private Location readLocation(String key) {
        if (config.isConfigurationSection(key + ".loc")) {
            final String worldName = config.getString(key + ".loc.world");
            final World world = worldName == null ? null : Bukkit.getWorld(worldName);
            if (world == null) return null;
            return new Location(world, config.getDouble(key + ".loc.x"), config.getDouble(key + ".loc.y"), config.getDouble(key + ".loc.z"),
                    (float) config.getDouble(key + ".loc.yaw"), (float) config.getDouble(key + ".loc.pitch"));
        }
        return config.getLocation(key + ".location"); // old format
    }

    private void writeLocation(String key, Location location) {
        config.set(key + ".location", null);
        config.set(key + ".loc.world", location.getWorld().getName());
        config.set(key + ".loc.x", location.getX());
        config.set(key + ".loc.y", location.getY());
        config.set(key + ".loc.z", location.getZ());
        config.set(key + ".loc.yaw", (double) location.getYaw());
        config.set(key + ".loc.pitch", (double) location.getPitch());
    }
    @Getter
    private final Int2ObjectMap<FakeNpc> npcs = new Int2ObjectOpenHashMap<>();

    /**
     * Creates a new NPC with the proper name and skin.
     */
    @Override
    public void createNpc(String name, Component nametag, String npcSkinPlayerName, Location location, @Nullable Kit kit) {
        final OfflinePlayer skinPlayer = BukkitPlayerManager.getOfflinePlayerByName(npcSkinPlayerName, false);
        final PlayerProfile skinProfile = new PlayerProfileBuilder()
                .setUuid(skinPlayer.getUniqueId())
                .setName(skinPlayer.getName())
                .setFetchProperties(true)
                .build();
        final UUID npcUuid = UUID.nameUUIDFromBytes(name.getBytes());
        final PlayerProfile profile = new PlayerProfileBuilder()
                .setName(npcUuid.toString().substring(0, 8))
                .setUuid(npcUuid)
                .setProperties(skinProfile.getProperties())
                .build();
        createNpc(name, profile, nametag, location, kit, true);
    }

    /**
     * Creates a new NPC with the given UUID and name, disregarding skin (lookups)
     */
    public void createNpc(UUID npcUuid, String npcName, Set<ProfileProperty> properties, Component nametag, Location location, @Nullable Kit kit, boolean save) {
        final PlayerProfile profile = new PlayerProfileBuilder()
                .setUuid(npcUuid)
                .setName(npcUuid.toString().substring(0, 8))
                .setFetchProperties(false)
                .build();
        if (properties != null)
            profile.setProperties(properties);
        createNpc(npcName, profile, nametag, location, kit, save);
    }

    /**
     * Creates a new NPC with the given profile.
     */
    public void createNpc(String name, PlayerProfile profile, Component nametag, Location location, @Nullable Kit kit, boolean save) {
        final FakeNpc npc = new FakeNpc(executor, packetHandler, name, profile, nametag, location, kit);
        npcs.put(npc.getEntityId(), npc);

        if (save) {
            config.set(npc.getProfile().getId().toString() + ".name", npc.getName());
            profile.getProperties().forEach(property -> {
                config.set(npc.getProfile().getId().toString() + ".properties." + property.getName() + ".value", property.getValue());
                if (property.isSigned())
                    config.set(npc.getProfile().getId().toString() + ".properties." + property.getName() + ".signature", property.getSignature());
            });
            config.set(npc.getProfile().getId().toString() + ".nametag", CC.serializeHex(nametag));
            writeLocation(npc.getProfile().getId().toString(), npc.getLocation());
            if (kit != null)
                config.set(npc.getProfile().getId().toString() + ".kit", kit.getName());
            try {
                config.save(file);
            } catch (IOException e) {
                me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            }
        }
    }

    public void removeNpc(Location location) {
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Location cannot be null and must have a valid world.");
        final List<FakeNpc> possibleNpcs = npcs.values().stream()
                .filter(npc -> npc.getLocation().getWorld().equals(location.getWorld()) &&
                        npc.getLocation().distanceSquared(location) < 3.0)
                .sorted(Comparator.comparingDouble(npc -> npc.getLocation().distanceSquared(location)))
                .toList();
        if (possibleNpcs.isEmpty()) throw new IllegalArgumentException("No NPC found near the specified location.");
        final FakeNpc npc = possibleNpcs.get(0);
        npc.destroyForAll();
        npcs.remove(npc.getEntityId());

        config.set(npc.getProfile().getId().toString(), null);
        try {
            config.save(file);
        } catch (IOException e) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
        }
    }

    // ------------------------------------------------------------------ edit existing NPCs

    private FakeNpc findNpc(String npcName) {
        if (npcName != null)
            for (final FakeNpc npc : npcs.values())
                if (npc.getName().equalsIgnoreCase(npcName))
                    return npc;
        throw new IllegalArgumentException("No NPC named '" + npcName + "' found.");
    }

    private void saveConfig() {
        try {
            config.save(file);
        } catch (IOException e) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
        }
    }

    @Override
    public Collection<String> getNpcNames() {
        return npcs.values().stream().map(FakeNpc::getName).sorted().toList();
    }

    @Override
    public void moveNpc(String npcName, Location location) {
        if (location == null || location.getWorld() == null)
            throw new IllegalArgumentException("Location cannot be null and must have a valid world.");
        final FakeNpc npc = findNpc(npcName);
        npc.setLocation(location);
        writeLocation(npc.getProfile().getId().toString(), npc.getLocation());
        saveConfig();
        npc.refresh(); // respawned at the new place by the visibility task
    }

    @Override
    public void renameNpc(String npcName, Component newNametag) {
        final FakeNpc npc = findNpc(npcName);
        npc.setNametag(newNametag);
        config.set(npc.getProfile().getId().toString() + ".nametag", CC.serializeHex(newNametag));
        saveConfig();
        npc.refresh();
    }

    @Override
    public void recolorNpc(String npcName, TextColor color) {
        final FakeNpc npc = findNpc(npcName);
        final Component old = npc.getNametag();
        final boolean bold = CC.serializeHex(old).toLowerCase().contains("&l");
        Component colored = Component.text(PlainTextComponentSerializer.plainText().serialize(old))
                .color(color)
                .decoration(TextDecoration.ITALIC, false);
        if (bold)
            colored = colored.decoration(TextDecoration.BOLD, true);
        renameNpc(npcName, colored);
    }

    @Override
    public boolean trigger(@Nullable Entity entity, String entityName, User user, boolean leftClick) {
        assert entity == null; // Entity is only used for Citizens NPCs
        if (entityName != null) {
            final me.pafias.pffa.portals.PortalManager portals = plugin.getSM().getPortalManager();
            if (portals != null && portals.isPortal(entityName)) { // Clicked on a portal npc (teleports to another world)
                portals.use(user.getPlayer(), entityName);
                return true;
            }
            Kit kit = kitManager.getKit(entityName);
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
                    boolean yes = guiManager.openSpawnGui(user, kit);
                    if (yes)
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
            Spawn spawn = spawnManager.getSpawn(entityName);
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
                    boolean yes = guiManager.openKitGui(user, spawn);
                    if (yes)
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
        if (identifier instanceof Integer entityId)
            return npcs.containsKey(entityId.intValue());
        else if (identifier instanceof Entity entity)
            return npcs.containsKey(entity.getEntityId());
        return false;
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T, R> R getNpc(T identifier) {
        if (identifier instanceof Integer entityId)
            return (R) npcs.get(entityId.intValue());
        else if (identifier instanceof Entity entity)
            return (R) npcs.get(entity.getEntityId());
        return null;
    }

    @Override
    public void shutdown() {
        plugin.getLogger().info("Shutting down Local NPC Manager...");
        visibilityTask.cancel();
        for (final FakeNpc npc : npcs.values())
            npc.destroyForAll();
        npcs.clear();
        PacketEvents.getAPI().getEventManager().unregisterListener(listener);
        HandlerList.unregisterAll(listener);
        if (worldListener != null) HandlerList.unregisterAll(worldListener);
        executor.shutdown();
        plugin.getLogger().info("Local NPC Manager shut down.");
    }

}
