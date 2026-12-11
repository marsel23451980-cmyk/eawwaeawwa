package me.pafias.pffa.disguise;

import com.destroystokyo.paper.profile.ProfileProperty;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.protocol.player.TextureProperty;
import com.github.retrooper.packetevents.protocol.player.UserProfile;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoRemove;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerInfoUpdate;
import io.github.retrooper.packetevents.util.SpigotConversionUtil;
import me.pafias.pffa.pFFA;
import me.pafias.putils.MojangPlayer;
import me.pafias.putils.MojangUtils;
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.TextReplacementConfig;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * /disguise: gives a player a random, never-seen, non-premium nickname and a random skin.
 * <p>
 * The real name is hidden at three levels:
 * <ul>
 *     <li>packets (PacketEvents): tab list, name tag, skin, UUID, scoreboard teams, system messages, tab-complete;</li>
 *     <li>Bukkit: display name, chat (re-sent as an unsigned system message), /msg and friends, command arguments;</li>
 *     <li>this plugin: every message that prints a player name goes through {@link #nameOf(Player)}.</li>
 * </ul>
 * Disguises live in memory only: they end when the player leaves.
 */
public class DisguiseManager {

    public record Disguise(UUID realUuid, String realName, String fakeName, UUID fakeUuid,
                           String skinValue, String skinSignature) {
        public List<TextureProperty> textures() {
            if (skinValue == null || skinSignature == null) return new ArrayList<>();
            final List<TextureProperty> list = new ArrayList<>();
            list.add(new TextureProperty("textures", skinValue, skinSignature));
            return list;
        }
    }

    private record Skin(String value, String signature) {
    }

    /** {@code departed} is set when the player left: their real name must still be rewritten for a while. */
    private record Retired(UUID realUuid, long expiresAt, Disguise departed) {
    }

    /** Old fake UUIDs stay mapped for a while: packets are encoded asynchronously, after the state already changed. */
    private static final long RETIRED_MILLIS = 15_000L;

    private static final String[] DEFAULT_SKIN_SOURCES = {"Notch", "jeb_", "Dinnerbone", "Grumm", "Searge", "TheMogMiner"};

    private static final String[] ADJECTIVES = {"Swift", "Silent", "Brave", "Lucky", "Crimson", "Frosty", "Shadow", "Wild",
            "Mighty", "Sneaky", "Cosmic", "Rusty", "Golden", "Dark", "Happy", "Angry", "Lazy", "Clever", "Toxic", "Pixel",
            "Neon", "Salty", "Funky", "Icy", "Stormy", "Rapid", "Blazing", "Mystic", "Ghost", "Tiny", "Epic", "Chill"};
    private static final String[] NOUNS = {"Fox", "Wolf", "Panda", "Tiger", "Falcon", "Dragon", "Ninja", "Knight", "Ghost",
            "Bear", "Eagle", "Shark", "Raven", "Viper", "Cobra", "Pirate", "Wizard", "Hunter", "Rogue", "Golem", "Creeper",
            "Zombie", "Phantom", "Bandit", "Samurai", "Otter", "Moose", "Lynx", "Gecko", "Badger", "Hornet", "Yeti"};

    private final pFFA plugin;
    private final boolean packetsOk;
    private final DisguisePacketListener packetListener;
    private final DisguiseListener bukkitListener;

    private final Map<UUID, Disguise> byReal = new ConcurrentHashMap<>();
    private final Map<String, UUID> byFakeName = new ConcurrentHashMap<>();
    private final Map<UUID, UUID> byFakeUuid = new ConcurrentHashMap<>();
    private final Map<String, UUID> realNames = new ConcurrentHashMap<>();
    private final Map<UUID, Retired> retired = new ConcurrentHashMap<>();
    private final List<Skin> skins = new CopyOnWriteArrayList<>();
    /** Real names (lower case) of everybody online: score packets are only remembered for these. */
    private final Set<String> onlineNames = ConcurrentHashMap.newKeySet();
    private volatile Pattern realNamePattern = null;
    /** real name (lower case) -> fake name, rebuilt whenever a disguise changes (read on every packet). */
    private volatile Map<String, String> realToFakeSnapshot = Map.of();
    /** Viewers with ffa.disguise.see: they get no rewriting at all (they see the real names). */
    private final Set<UUID> staff = ConcurrentHashMap.newKeySet();
    /** Names (lower case) that were ever seen on this server: a fake nickname is never one of them. */
    private final Set<String> knownNames = ConcurrentHashMap.newKeySet();
    private volatile List<String> nameBlacklist = List.of();
    /** The Mojang API refused us (429 / 5xx / unreachable): no nickname is handed out until then. */
    private volatile long mojangPausedUntil = 0L;
    private volatile boolean tabWarned = false;
    private final Map<String, Skin> skinBySource = new ConcurrentHashMap<>();
    /** Nicknames the Mojang API already said are free: /disguise is instant and survives a Mojang outage. */
    private final Deque<String> namePool = new ConcurrentLinkedDeque<>();
    private final AtomicBoolean poolFilling = new AtomicBoolean(false);
    /** Skins learned from players who joined (disguise.learn_player_skins), keys "p_<uuid>". */
    private final Set<String> learnedSkinKeys = ConcurrentHashMap.newKeySet();
    private final File savedFile;
    private final Object savedLock = new Object();
    private final Object skinFileLock = new Object();
    private final Object logLock = new Object();
    private final File skinCacheFile;
    private final File logFile;
    private static final DateTimeFormatter LOG_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public DisguiseManager(pFFA plugin) {
        this.plugin = plugin;
        this.skinCacheFile = new File(plugin.getDataFolder(), "disguise_skins.yml");
        this.logFile = new File(plugin.getDataFolder(), "disguise.log");
        this.savedFile = new File(plugin.getDataFolder(), "disguise_saved.yml");
        loadBlacklist();

        boolean ok = false;
        if (plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
            try {
                ok = PacketEvents.getAPI().getServerManager().getVersion().isNewerThanOrEquals(ServerVersion.V_1_20_2);
            } catch (Throwable ignored) {
            }
        }
        packetsOk = ok;

        for (final Player online : Bukkit.getOnlinePlayers()) {
            onlineNames.add(online.getName().toLowerCase(Locale.ROOT));
            knownNames.add(online.getName().toLowerCase(Locale.ROOT));
        }
        refreshStaffAll();
        // Everybody who ever joined (playerdata): their names are never given out as a fake nickname
        Tasks.runAsync(() -> {
            try {
                for (final OfflinePlayer offline : Bukkit.getOfflinePlayers())
                    if (offline.getName() != null) knownNames.add(offline.getName().toLowerCase(Locale.ROOT));
            } catch (Throwable ignored) {
            }
        });

        bukkitListener = new DisguiseListener(plugin, this);
        plugin.getServer().getPluginManager().registerEvents(bukkitListener, plugin);

        if (packetsOk) {
            packetListener = new DisguisePacketListener(plugin, this);
            PacketEvents.getAPI().getEventManager().registerListener(packetListener);
            loadSkins();
            Tasks.runLaterSync(100L, this::refillNamePool);
        } else {
            packetListener = null;
            plugin.getLogger().info("/disguise is unavailable: it needs packetevents and a 1.20.2+ server.");
        }
    }

    /**
     * Also runs on /ffa reload: clients must not keep the fake names / UUIDs after the mapping is gone,
     * so every disguised player is shown again under the real identity before the listener is removed.
     */
    public void shutdown() {
        final List<Player> disguised = new ArrayList<>();
        final Map<Player, List<Player>> viewersOf = new HashMap<>();
        for (final Player player : new ArrayList<>(Bukkit.getOnlinePlayers())) {
            final Disguise disguise = byReal.get(player.getUniqueId());
            if (disguise == null) continue;
            disguised.add(player);
            try {
                viewersOf.put(player, hideFromViewers(player));
                dropFromTab(player.getUniqueId(), disguise.fakeUuid());
                player.displayName(null);
                player.playerListName(null);
                tab(player, false, null);
            } catch (Throwable ignored) {
            }
        }
        byReal.clear();
        byFakeName.clear();
        byFakeUuid.clear();
        realNames.clear();
        retired.clear();
        rebuildPattern();
        if (packetListener != null) {
            try {
                PacketEvents.getAPI().getEventManager().unregisterListener(packetListener);
            } catch (Throwable ignored) {
            }
        }
        for (final Player player : disguised) {
            try {
                refreshSelf(player);
                showToViewers(player, viewersOf.getOrDefault(player, List.of()));
            } catch (Throwable ignored) {
            }
        }
    }

    // ------------------------------------------------------------------ static helpers (null-safe)

    private static DisguiseManager instance() {
        final pFFA plugin = pFFA.get();
        if (plugin == null || plugin.getSM() == null) return null;
        return plugin.getSM().getDisguiseManager();
    }

    /** The name other players must see: the fake nickname while disguised, the real one otherwise. */
    public static String nameOf(Player player) {
        final DisguiseManager manager = instance();
        if (manager == null) return player.getName();
        final Disguise disguise = manager.byReal.get(player.getUniqueId());
        return disguise == null ? player.getName() : disguise.fakeName();
    }

    /** The current disguise of the player, or null (also null when the disguise system is not running). */
    public static Disguise disguiseOf(Player player) {
        final DisguiseManager manager = instance();
        return manager == null ? null : manager.byReal.get(player.getUniqueId());
    }

    /** Same as {@link #nameOf(Player)} for a UUID (e.g. from stored data); returns {@code fallback} if not disguised. */
    public static String nameOf(UUID uuid, String fallback) {
        final DisguiseManager manager = instance();
        if (manager == null || uuid == null) return fallback;
        final Disguise disguise = manager.byReal.get(uuid);
        return disguise == null ? fallback : disguise.fakeName();
    }

    // ------------------------------------------------------------------ queries

    public boolean isAvailable() {
        return packetsOk && plugin.getConfig().getBoolean("disguise.enabled", true);
    }

    public boolean isDisguised(Player player) {
        return byReal.containsKey(player.getUniqueId());
    }

    public Disguise get(UUID realUuid) {
        return realUuid == null ? null : byReal.get(realUuid);
    }

    public Disguise getByFakeName(String name) {
        if (name == null) return null;
        final UUID real = byFakeName.get(name.toLowerCase(Locale.ROOT));
        return real == null ? null : byReal.get(real);
    }

    /** The disguise of the player whose REAL name this is, or null. */
    public Disguise getByRealName(String name) {
        if (name == null) return null;
        final UUID real = realNames.get(name.toLowerCase(Locale.ROOT));
        return real == null ? null : byReal.get(real);
    }

    public boolean isOnlineName(String name) {
        return name != null && onlineNames.contains(name.toLowerCase(Locale.ROOT));
    }

    /** Whether the name is the REAL name of somebody who is disguised right now. */
    public boolean isRealNameOfDisguised(String name) {
        return name != null && realNames.containsKey(name.toLowerCase(Locale.ROOT));
    }

    public UUID realUuidOfDisguisedName(String realName) {
        return realName == null ? null : realNames.get(realName.toLowerCase(Locale.ROOT));
    }

    /** True while there is anything the packet rewriting has to do. */
    public boolean isActive() {
        purgeRetired();
        return !byReal.isEmpty() || !retired.isEmpty();
    }

    /** Every fake UUID a client may currently know for this player (current one and recently retired ones). */
    public Set<UUID> fakeUuidsOf(UUID realUuid) {
        final Set<UUID> set = new HashSet<>();
        final Disguise current = byReal.get(realUuid);
        if (current != null) set.add(current.fakeUuid());
        final long now = System.currentTimeMillis();
        for (final Map.Entry<UUID, Retired> entry : retired.entrySet())
            if (entry.getValue().realUuid().equals(realUuid) && entry.getValue().expiresAt() > now)
                set.add(entry.getKey());
        return set;
    }

    /**
     * Resolves a player typed by a user: the fake name finds the disguised player, the real name of a
     * disguised player finds nobody (the player must look offline), anything else is a normal lookup.
     */
    public Player resolve(String name) {
        return resolve(name, false);
    }

    /** Staff ({@code seesReal}) may also find a disguised player by their real name. */
    public Player resolve(String name, boolean seesReal) {
        if (name == null) return null;
        final Disguise disguise = getByFakeName(name);
        if (disguise != null) return Bukkit.getPlayer(disguise.realUuid());
        if (isRealNameOfDisguised(name)) return seesReal ? Bukkit.getPlayerExact(name) : null;
        return Bukkit.getPlayerExact(name);
    }

    /**
     * The disguise whose real name this is, also for a player who has just left (their quit / removal packets
     * still carry the real name for a few seconds). Used by the packet rewriting only.
     */
    public Disguise getByRealNameForPackets(String name) {
        if (name == null) return null;
        final Disguise current = getByRealName(name);
        if (current != null || retired.isEmpty()) return current;
        final long now = System.currentTimeMillis();
        for (final Retired entry : retired.values()) {
            final Disguise departed = entry.departed();
            if (departed != null && entry.expiresAt() > now && departed.realName().equalsIgnoreCase(name))
                return departed;
        }
        return null;
    }

    /** The real UUID behind a fake UUID a client knows (current or recently retired), or null. */
    public UUID realUuidOfFakeUuid(UUID fakeUuid) {
        if (fakeUuid == null) return null;
        final UUID real = byFakeUuid.get(fakeUuid);
        if (real != null) return real;
        final Retired entry = retired.get(fakeUuid);
        return entry != null && entry.expiresAt() > System.currentTimeMillis() ? entry.realUuid() : null;
    }

    /** real name (lower case) -> fake name, for every current disguise (and players who just left). Never modified. */
    public Map<String, String> realToFake() {
        return realToFakeSnapshot;
    }

    /** Replaces the real name of every disguised player in the component with their fake name. */
    public Component sanitize(Component component) {
        final Pattern pattern = realNamePattern;
        if (pattern == null || component == null) return component;
        final Map<String, String> map = realToFakeSnapshot;
        if (map.isEmpty()) return component;
        final Component replaced = component.replaceText(TextReplacementConfig.builder()
                .match(pattern)
                .replacement((match, builder) -> Component.text(map.getOrDefault(match.group().toLowerCase(Locale.ROOT), match.group())))
                .build());
        return scrub(replaced);
    }

    /**
     * Vanilla name components carry the real identity outside the text too: the hover "show entity" (real UUID and
     * name) and the shift-click insertion (the real UUID). Both are replaced; hover texts are sanitized as well.
     * Returns the same instance when nothing had to change.
     */
    private Component scrub(Component component) {
        Component out = component;
        final Style style = component.style();
        final Style newStyle = scrubStyle(style);
        if (newStyle != style) out = out.style(newStyle);

        final List<Component> children = out.children();
        if (!children.isEmpty()) {
            List<Component> changed = null;
            for (int i = 0; i < children.size(); i++) {
                final Component child = children.get(i);
                final Component scrubbed = scrub(child);
                if (scrubbed != child) {
                    if (changed == null) changed = new ArrayList<>(children);
                    changed.set(i, scrubbed);
                }
            }
            if (changed != null) out = out.children(changed);
        }

        if (out instanceof TranslatableComponent translatable && !translatable.arguments().isEmpty()) {
            final List<TranslationArgument> args = translatable.arguments();
            List<TranslationArgument> changed = null;
            for (int i = 0; i < args.size(); i++) {
                final TranslationArgument argument = args.get(i);
                if (!(argument.value() instanceof Component inner)) continue;
                final Component scrubbed = scrub(inner);
                if (scrubbed != inner) {
                    if (changed == null) changed = new ArrayList<>(args);
                    changed.set(i, TranslationArgument.component(scrubbed));
                }
            }
            if (changed != null) out = translatable.arguments(changed);
        }
        return out;
    }

    private Style scrubStyle(Style style) {
        Style result = style;
        final HoverEvent<?> hover = style.hoverEvent();
        if (hover != null) {
            final Object value = hover.value();
            if (hover.action() == HoverEvent.Action.SHOW_ENTITY && value instanceof HoverEvent.ShowEntity entity) {
                final Disguise disguise = byReal.get(entity.id());
                if (disguise != null) {
                    result = result.hoverEvent(HoverEvent.showEntity(HoverEvent.ShowEntity.showEntity(
                            entity.type(), disguise.fakeUuid(), Component.text(disguise.fakeName()))));
                }
            } else if (hover.action() == HoverEvent.Action.SHOW_TEXT && value instanceof Component text) {
                final Component sanitized = sanitize(text);
                if (!sanitized.equals(text)) result = result.hoverEvent(HoverEvent.showText(sanitized));
            }
        }
        final String insertion = style.insertion();
        if (insertion != null && insertion.length() == 36) {
            try {
                final Disguise disguise = byReal.get(UUID.fromString(insertion));
                if (disguise != null) result = result.insertion(disguise.fakeUuid().toString());
            } catch (IllegalArgumentException ignored) {
            }
        } else if (insertion != null) {
            final String fake = realToFakeSnapshot.get(insertion.toLowerCase(Locale.ROOT));
            if (fake != null) result = result.insertion(fake);
        }
        return result;
    }

    /** Like {@link #sanitize(Component)}, but only walks the component when its plain text really contains a real name (action bar). */
    public Component sanitizeFast(Component component) {
        final Pattern pattern = realNamePattern;
        if (pattern == null || component == null) return component;
        final String plain = PlainTextComponentSerializer.plainText().serialize(component);
        if (!pattern.matcher(plain).find()) return component;
        return sanitize(component);
    }

    /** Same as {@link #sanitize(Component)} for plain strings. */
    public String sanitize(String text) {
        final Pattern pattern = realNamePattern;
        if (pattern == null || text == null) return text;
        final Map<String, String> map = realToFakeSnapshot;
        return pattern.matcher(text).replaceAll(match ->
                java.util.regex.Matcher.quoteReplacement(map.getOrDefault(match.group().toLowerCase(Locale.ROOT), match.group())));
    }

    /** Rebuilds the name pattern and the real -> fake snapshot. Includes players who left a moment ago. */
    private synchronized void rebuildPattern() {
        final long now = System.currentTimeMillis();
        final Map<String, String> map = new HashMap<>();
        for (final Disguise disguise : byReal.values())
            map.put(disguise.realName().toLowerCase(Locale.ROOT), disguise.fakeName());
        for (final Retired entry : retired.values())
            if (entry.departed() != null && entry.expiresAt() > now)
                map.put(entry.departed().realName().toLowerCase(Locale.ROOT), entry.departed().fakeName());
        realToFakeSnapshot = Collections.unmodifiableMap(map);
        final List<String> names = new ArrayList<>();
        for (final String real : map.keySet())
            names.add(Pattern.quote(real));
        realNamePattern = names.isEmpty() ? null : Pattern.compile(
                "(?<![A-Za-z0-9_])(" + String.join("|", names) + ")(?![A-Za-z0-9_])", Pattern.CASE_INSENSITIVE);
    }

    private void purgeRetired() {
        if (retired.isEmpty()) return;
        final long now = System.currentTimeMillis();
        boolean departedRemoved = false;
        for (final Iterator<Map.Entry<UUID, Retired>> it = retired.entrySet().iterator(); it.hasNext(); ) {
            final Retired entry = it.next().getValue();
            if (entry.expiresAt() > now) continue;
            if (entry.departed() != null) departedRemoved = true;
            it.remove();
        }
        if (departedRemoved) rebuildPattern();
    }

    // ------------------------------------------------------------------ staff (ffa.disguise.see)

    /** Staff with ffa.disguise.see see every real name: nothing is rewritten for them. */
    public boolean isStaffViewer(UUID uuid) {
        return uuid != null && staff.contains(uuid);
    }

    public void refreshStaff(Player player) {
        if (plugin.getConfig().getBoolean("disguise.staff_see_real", true) && player.hasPermission("ffa.disguise.see"))
            staff.add(player.getUniqueId());
        else
            staff.remove(player.getUniqueId());
    }

    private void refreshStaffAll() {
        for (final Player online : Bukkit.getOnlinePlayers())
            refreshStaff(online);
    }

    /** Every current disguise (for /disguise list). */
    public Collection<Disguise> all() {
        return new ArrayList<>(byReal.values());
    }

    // ------------------------------------------------------------------ log file

    /** Appends a line to plugins/pFFA/disguise.log (staff can still find out who said / did what). */
    public void log(String line) {
        if (!plugin.getConfig().getBoolean("disguise.log_to_file", true)) return;
        final String text = "[" + LocalDateTime.now().format(LOG_TIME) + "] " + line + System.lineSeparator();
        final Runnable write = () -> {
            synchronized (logLock) {
                try {
                    Files.createDirectories(logFile.getParentFile().toPath());
                    Files.writeString(logFile.toPath(), text, java.nio.charset.StandardCharsets.UTF_8,
                            StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                } catch (IOException ignored) {
                }
            }
        };
        try {
            Tasks.runAsync(write);
        } catch (Throwable disabled) { // plugin is shutting down: no scheduler any more
            write.run();
        }
    }

    private void loadBlacklist() {
        final List<String> list = new ArrayList<>();
        for (final String word : plugin.getConfig().getStringList("disguise.name_blacklist"))
            if (word != null && !word.isBlank()) list.add(word.toLowerCase(Locale.ROOT));
        nameBlacklist = list;
    }

    // ------------------------------------------------------------------ skins

    /**
     * Skins come from the cache file first (works offline, and right at startup), the sources that are not cached
     * yet are fetched from Mojang one by one and retried later when that fails. A source is a name or a UUID.
     */
    private void loadSkins() {
        final ConfigurationSection cached = YamlConfiguration.loadConfiguration(skinCacheFile).getConfigurationSection("skins");
        if (cached != null) {
            for (final String key : cached.getKeys(false)) {
                final String value = cached.getString(key + ".value");
                final String signature = cached.getString(key + ".signature");
                if (value == null || signature == null) continue;
                final Skin skin = new Skin(value, signature);
                skinBySource.put(key, skin);
                skins.add(skin);
                if (key.startsWith("p_")) learnedSkinKeys.add(key);
            }
        }
        List<String> sources = plugin.getConfig().getStringList("disguise.skin_sources");
        if (sources.isEmpty()) sources = Arrays.asList(DEFAULT_SKIN_SOURCES);
        int delay = 0;
        for (final String source : sources) {
            if (source == null || source.isBlank() || skinBySource.containsKey(skinKey(source))) continue;
            final String trimmed = source.trim();
            Tasks.runLaterAsync(delay += 12, () -> fetchSkin(trimmed, 1));
        }
        plugin.getLogger().info("Disguise: " + skins.size() + " skin(s) loaded from the cache"
                + (delay > 0 ? ", fetching " + (delay / 12) + " more from Mojang." : "."));
    }

    private static String skinKey(String source) {
        return source.trim().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
    }

    private static UUID parseUuid(String input) {
        try {
            if (input.length() == 32)
                return UUID.fromString(input.replaceFirst("(\\p{XDigit}{8})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}{4})(\\p{XDigit}+)", "$1-$2-$3-$4-$5"));
            if (input.length() == 36) return UUID.fromString(input);
        } catch (IllegalArgumentException ignored) {
        }
        return null;
    }

    /** Async. Retries (30 s, 60 s, ...) up to 5 times: the session server rate-limits and may be down at startup. */
    private void fetchSkin(String source, int attempt) {
        boolean ok = false;
        try {
            UUID uuid = parseUuid(source);
            if (uuid == null) {
                final MojangPlayer mojangPlayer = MojangUtils.getMojangPlayerByName(source);
                if (mojangPlayer != null) uuid = mojangPlayer.getUniqueId();
            }
            final String[] textures = uuid == null ? null : MojangUtils.getSignedTextures(uuid);
            if (textures != null) {
                final Skin skin = new Skin(textures[0], textures[1]);
                final String key = skinKey(source);
                if (skinBySource.putIfAbsent(key, skin) == null) skins.add(skin);
                saveSkinCache(key, skin);
                ok = true;
            }
        } catch (Throwable ignored) {
        }
        if (!ok && attempt < 5) {
            try {
                Tasks.runLaterAsync(20L * 30 * attempt, () -> fetchSkin(source, attempt + 1));
            } catch (Throwable ignored) { // plugin disabled meanwhile
            }
        } else if (!ok) {
            plugin.getLogger().warning("Disguise: could not fetch the skin of '" + source + "'.");
        }
    }

    private void saveSkinCache(String key, Skin skin) {
        synchronized (skinFileLock) {
            try {
                final YamlConfiguration yml = YamlConfiguration.loadConfiguration(skinCacheFile);
                yml.set("skins." + key + ".value", skin.value());
                yml.set("skins." + key + ".signature", skin.signature());
                Files.createDirectories(skinCacheFile.getParentFile().toPath());
                yml.save(skinCacheFile);
            } catch (Exception ignored) {
            }
        }
    }

    /** null = no textures, the client then shows the default Steve / Alex skin of the (fake) UUID. */
    private Skin randomSkin() {
        if (skins.isEmpty()) return null;
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final String mode = plugin.getConfig().getString("disguise.skin_mode", "mixed");
        if ("default".equalsIgnoreCase(mode)) return null;
        // mixed: one pick in (pool size + 2) is a default skin, so Steve / Alex also show up
        if ("mixed".equalsIgnoreCase(mode) && random.nextInt(skins.size() + 2) < 2) return null;
        return skins.get(random.nextInt(skins.size()));
    }

    /**
     * disguise.learn_player_skins: the (signed) skin of a player who joins becomes one more random skin.
     * Capped by disguise.max_learned_skins, the oldest ones are not removed from the cache file but not loaded again.
     */
    private void learnSkin(Player player) {
        if (!packetsOk || !plugin.getConfig().getBoolean("disguise.learn_player_skins", false)) return;
        final int max = plugin.getConfig().getInt("disguise.max_learned_skins", 40);
        if (learnedSkinKeys.size() >= max) return;
        final String key = "p_" + player.getUniqueId();
        if (learnedSkinKeys.contains(key)) return;
        for (final ProfileProperty property : player.getPlayerProfile().getProperties()) {
            if (!property.getName().equals("textures") || property.getSignature() == null) continue;
            final Skin skin = new Skin(property.getValue(), property.getSignature());
            if (skinBySource.putIfAbsent(key, skin) == null) {
                skins.add(skin);
                learnedSkinKeys.add(key);
                final String savedKey = key;
                Tasks.runAsync(() -> saveSkinCache(savedKey, skin));
            }
            return;
        }
    }

    // ------------------------------------------------------------------ names

    private static String randomCandidate() {
        final ThreadLocalRandom random = ThreadLocalRandom.current();
        final String adjective = ADJECTIVES[random.nextInt(ADJECTIVES.length)];
        final String noun = NOUNS[random.nextInt(NOUNS.length)];
        final String name = switch (random.nextInt(4)) {
            case 0 -> adjective + noun + random.nextInt(10, 100);
            case 1 -> noun + "_" + random.nextInt(100, 1000);
            case 2 -> adjective + "_" + noun + random.nextInt(1, 10);
            default -> adjective + noun + random.nextInt(1000, 10000);
        };
        return name.length() > 16 ? name.substring(0, 16) : name;
    }

    /** Thread safe (concurrent sets only): used to throw away candidates before the Mojang API is asked. */
    private boolean locallyFreeFast(String name) {
        final String lower = name.toLowerCase(Locale.ROOT);
        for (final String bad : nameBlacklist)
            if (lower.contains(bad)) return false;
        return !byFakeName.containsKey(lower) && !realNames.containsKey(lower)
                && !onlineNames.contains(lower) && !knownNames.contains(lower);
    }

    /** Main thread only. The name must not belong to anybody who ever joined this server or is online / disguised now. */
    private boolean locallyFree(String name) {
        if (!locallyFreeFast(name)) return false;
        if (Bukkit.getPlayerExact(name) != null) return false;
        if (Bukkit.getOfflinePlayerIfCached(name) != null) return false;
        final UUID offlineUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        final OfflinePlayer offline = Bukkit.getOfflinePlayer(offlineUuid);
        return !offline.hasPlayedBefore();
    }

    /**
     * Finds a free name: the Mojang API must answer "no such account" (404 / 204) and the server must never have
     * seen it. Any other answer (429, 5xx, no connection) is NOT "free": a nickname is only handed out when Mojang
     * said so, unless disguise.require_mojang_check is false. Calls back on the main thread, null if nothing was found.
     */
    private void findName(int attempts, Consumer<String> callback) {
        // A name that Mojang already confirmed as free: instant, and works while the API is down
        String pooled;
        while ((pooled = namePool.pollFirst()) != null) {
            if (locallyFree(pooled)) {
                refillNamePool();
                callback.accept(pooled);
                return;
            }
        }
        if (System.currentTimeMillis() < mojangPausedUntil) {
            callback.accept(null);
            return;
        }
        final boolean strict = plugin.getConfig().getBoolean("disguise.require_mojang_check", true);
        Tasks.runAsync(() -> {
            String candidate = null;
            for (int i = 0; i < 20 && candidate == null; i++) {
                final String name = randomCandidate();
                if (locallyFreeFast(name)) candidate = name;
            }
            if (candidate == null) {
                Tasks.runSync(() -> callback.accept(null));
                return;
            }
            final String name = candidate;
            final int status = MojangUtils.lookupStatus(name); // 200 = premium account exists, 404 / 204 = it does not
            Tasks.runSync(() -> {
                if (status == 404 || status == 204) {
                    if (locallyFree(name)) callback.accept(name);
                    else retryFindName(attempts, callback);
                } else if (status == 429 || status >= 500 || status < 0) {
                    mojangPausedUntil = System.currentTimeMillis() + (status == 429 ? 60_000L : 15_000L);
                    plugin.getLogger().warning("Disguise: the Mojang API answered " + status + " (nicknames paused for "
                            + (status == 429 ? 60 : 15) + "s).");
                    if (!strict && locallyFree(name)) callback.accept(name);
                    else callback.accept(null);
                } else {
                    retryFindName(attempts, callback); // 200 (premium name) or something unexpected: try another name
                }
            });
        });
    }

    private void retryFindName(int attempts, Consumer<String> callback) {
        if (attempts > 1) findName(attempts - 1, callback);
        else callback.accept(null);
    }

    /** Keeps {@code disguise.name_pool_size} Mojang-verified nicknames ready. Async, one lookup at a time. */
    private void refillNamePool() {
        final int target = plugin.getConfig().getInt("disguise.name_pool_size", 10);
        if (!packetsOk || target <= 0 || namePool.size() >= target) return;
        if (!poolFilling.compareAndSet(false, true)) return;
        try {
            Tasks.runAsync(() -> {
                try {
                    int guard = 0;
                    while (namePool.size() < target && guard++ < target * 6
                            && System.currentTimeMillis() >= mojangPausedUntil && plugin.isEnabled()) {
                        final String name = randomCandidate();
                        if (!locallyFreeFast(name) || namePool.contains(name)) continue;
                        final int status = MojangUtils.lookupStatus(name);
                        if (status == 404 || status == 204) {
                            namePool.addLast(name);
                        } else if (status == 429 || status >= 500 || status < 0) {
                            mojangPausedUntil = System.currentTimeMillis() + (status == 429 ? 60_000L : 15_000L);
                            break;
                        }
                        try {
                            Thread.sleep(250L); // do not hammer the API
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                } finally {
                    poolFilling.set(false);
                }
            });
        } catch (Throwable t) { // plugin shutting down
            poolFilling.set(false);
        }
    }

    /** Names a staff member may choose: 3-16 characters, no one else's real / fake / online name. */
    public static boolean isValidNickname(String name) {
        return name != null && name.matches("[A-Za-z0-9_]{3,16}");
    }

    /** Main thread. Why a staff-chosen nickname cannot be used, or null if it is fine. */
    public String nicknameProblem(Player player, String name) {
        if (!isValidNickname(name)) return "A nickname has 3-16 letters, digits or underscores.";
        final String lower = name.toLowerCase(Locale.ROOT);
        final UUID fakeOwner = byFakeName.get(lower);
        if (fakeOwner != null && !fakeOwner.equals(player.getUniqueId())) return "That nickname is already used by another disguise.";
        if (realNames.containsKey(lower) || onlineNames.contains(lower) || Bukkit.getPlayerExact(name) != null)
            return "That is the name of a real player.";
        return null;
    }

    /** Main thread: disguise with a chosen nickname (staff). Calls back with the disguise, or null if the player left. */
    public void disguiseAs(Player player, String name, Consumer<Disguise> callback) {
        if (!player.isOnline()) {
            callback.accept(null);
            return;
        }
        final Disguise disguise = build(player, name, randomSkin());
        install(player, disguise);
        callback.accept(disguise);
    }

    private Disguise build(Player player, String name, Skin skin) {
        final UUID fakeUuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        return new Disguise(player.getUniqueId(), player.getName(), name, fakeUuid,
                skin == null ? null : skin.value(), skin == null ? null : skin.signature());
    }

    // ------------------------------------------------------------------ disguise / undisguise

    /** Main thread. Calls back (main thread) with the new disguise, or null if no nickname could be generated. */
    public void disguise(Player player, Consumer<Disguise> callback) {
        findName(8, name -> {
            if (!player.isOnline() || name == null) {
                callback.accept(null);
                return;
            }
            final Disguise disguise = build(player, name, randomSkin());
            install(player, disguise);
            callback.accept(disguise);
        });
    }

    /** @return false if the player was not disguised */
    public boolean undisguise(Player player) {
        final UUID uuid = player.getUniqueId();
        if (!byReal.containsKey(uuid)) return false;

        refreshStaffAll();
        final Disguise old = byReal.get(uuid);
        final List<Player> viewers = hideFromViewers(player);
        forget(uuid, false);
        dropFromTab(uuid, old.fakeUuid());
        player.displayName(null);
        player.playerListName(null);
        tab(player, false, null);
        refreshSelf(player);
        Tasks.runLaterSync(3L, () -> {
            dropFromTab(uuid, old.fakeUuid());
            showToViewers(player, viewers);
        });
        // Ping in tab + health under the name, under the real name again
        Tasks.runLaterSync(6L, () -> {
            if (player.isOnline() && !isDisguised(player) && packetListener != null)
                packetListener.resendScores(player.getName(), player.getName());
        });
        deleteSaved(uuid);
        log(old.realName() + " is no longer disguised as " + old.fakeName());
        Bukkit.getPluginManager().callEvent(new PlayerUndisguiseEvent(player, old));
        return true;
    }

    /** Called when the player joins. */
    public void onJoin(Player player) {
        final String lower = player.getName().toLowerCase(Locale.ROOT);
        onlineNames.add(lower);
        knownNames.add(lower);
        // Back within a few seconds of leaving: their real name must not be rewritten to the old nickname any more
        boolean rejoined = false;
        for (final Map.Entry<UUID, Retired> entry : retired.entrySet()) {
            final Retired value = entry.getValue();
            if (value.departed() != null && value.departed().realName().equalsIgnoreCase(player.getName())) {
                entry.setValue(new Retired(value.realUuid(), value.expiresAt(), null));
                rejoined = true;
            }
        }
        if (rejoined) rebuildPattern();
        refreshStaff(player);
        // permission plugins sometimes finish loading a tick later
        Tasks.runLaterSync(10L, () -> {
            if (player.isOnline()) refreshStaff(player);
        });
        try {
            learnSkin(player);
        } catch (Throwable ignored) {
        }
        restoreSaved(player);
    }

    // ------------------------------------------------------------------ remembered disguise (disguise.remember)

    private void saveDisguise(Disguise disguise) {
        if (!plugin.getConfig().getBoolean("disguise.remember", false)) return;
        Tasks.runAsync(() -> {
            synchronized (savedLock) {
                try {
                    final YamlConfiguration yml = YamlConfiguration.loadConfiguration(savedFile);
                    final String base = disguise.realUuid().toString();
                    yml.set(base + ".name", disguise.fakeName());
                    yml.set(base + ".value", disguise.skinValue());
                    yml.set(base + ".signature", disguise.skinSignature());
                    Files.createDirectories(savedFile.getParentFile().toPath());
                    yml.save(savedFile);
                } catch (Exception ignored) {
                }
            }
        });
    }

    private void deleteSaved(UUID uuid) {
        if (!savedFile.exists()) return;
        Tasks.runAsync(() -> {
            synchronized (savedLock) {
                try {
                    final YamlConfiguration yml = YamlConfiguration.loadConfiguration(savedFile);
                    if (!yml.contains(uuid.toString())) return;
                    yml.set(uuid.toString(), null);
                    yml.save(savedFile);
                } catch (Exception ignored) {
                }
            }
        });
    }

    /** The same nickname and skin come back after a rejoin (only if nobody else uses that nickname now). */
    private void restoreSaved(Player player) {
        if (!isAvailable() || !plugin.getConfig().getBoolean("disguise.remember", false)) return;
        if (player.hasPermission("ffa.disguise.auto")) return; // those get a fresh identity on every join
        Tasks.runAsync(() -> {
            final String name;
            final String value;
            final String signature;
            synchronized (savedLock) {
                final YamlConfiguration yml = YamlConfiguration.loadConfiguration(savedFile);
                final ConfigurationSection section = yml.getConfigurationSection(player.getUniqueId().toString());
                if (section == null) return;
                name = section.getString("name");
                value = section.getString("value");
                signature = section.getString("signature");
            }
            if (name == null) return;
            Tasks.runLaterSync(30L, () -> {
                if (!player.isOnline() || isDisguised(player)) return;
                final String lower = name.toLowerCase(Locale.ROOT);
                if (byFakeName.containsKey(lower) || !locallyFree(name)) {
                    deleteSaved(player.getUniqueId()); // taken meanwhile: a new one is generated on the next /disguise
                    return;
                }
                final Skin skin = value != null && signature != null ? new Skin(value, signature) : null;
                install(player, build(player, name, skin));
                player.sendMessage(Component.text("You are disguised as " + name + " again. Use /undisguise to turn it off.",
                        net.kyori.adventure.text.format.NamedTextColor.GREEN));
            });
        });
    }

    /**
     * Called when the player leaves. Clients still receive removal / quit packets with the real name for a moment:
     * the disguise stays known for the packet rewriting for {@link #RETIRED_MILLIS}.
     */
    public void onQuit(Player player) {
        staff.remove(player.getUniqueId());
        forget(player.getUniqueId(), true);
        onlineNames.remove(player.getName().toLowerCase(Locale.ROOT));
        if (packetListener != null) packetListener.forget(player.getUniqueId(), player.getName());
    }

    private void install(Player player, Disguise disguise) {
        final UUID uuid = player.getUniqueId();
        refreshStaffAll();
        final Disguise old = byReal.get(uuid);
        final List<Player> viewers = hideFromViewers(player);

        forget(uuid, false); // retires the previous fake UUID, if any
        if (old != null) dropFromTab(uuid, old.fakeUuid());
        byReal.put(uuid, disguise);
        byFakeName.put(disguise.fakeName().toLowerCase(Locale.ROOT), uuid);
        byFakeUuid.put(disguise.fakeUuid(), uuid);
        realNames.put(disguise.realName().toLowerCase(Locale.ROOT), uuid);
        rebuildPattern();

        player.displayName(Component.text(disguise.fakeName()));
        player.playerListName(Component.text(disguise.fakeName()));
        tab(player, true, disguise.fakeName());
        refreshSelf(player);
        Tasks.runLaterSync(3L, () -> {
            if (old != null) dropFromTab(uuid, old.fakeUuid());
            showToViewers(player, viewers);
        });
        // TAB only sends a score when it changes: send ping / health again under the fake name now,
        // otherwise the health under the name shows the "NPC" default until the next hit
        Tasks.runLaterSync(6L, () -> {
            final Disguise current = byReal.get(uuid);
            if (player.isOnline() && current == disguise && packetListener != null)
                packetListener.resendScores(disguise.realName(), disguise.fakeName());
        });
        saveDisguise(disguise);
        log(disguise.realName() + " is now disguised as " + disguise.fakeName());
        Bukkit.getPluginManager().callEvent(new PlayerDisguiseEvent(player, disguise));
    }

    /**
     * Removes an old fake tab entry from every other client, directly. hide/show alone is not reliable for this
     * (the removal packet can be rewritten too late), and the old nickname then stays in the tab list forever.
     */
    private void dropFromTab(UUID owner, UUID fakeUuid) {
        if (!packetsOk || fakeUuid == null) return;
        for (final Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(owner)) continue;
            try {
                PacketEvents.getAPI().getPlayerManager().sendPacket(viewer, new WrapperPlayServerPlayerInfoRemove(fakeUuid));
            } catch (Throwable ignored) {
            }
        }
    }

    private void forget(UUID uuid, boolean departed) {
        final Disguise old = byReal.remove(uuid);
        if (old != null) {
            byFakeName.remove(old.fakeName().toLowerCase(Locale.ROOT));
            byFakeUuid.remove(old.fakeUuid());
            realNames.remove(old.realName().toLowerCase(Locale.ROOT));
            retired.put(old.fakeUuid(), new Retired(uuid, System.currentTimeMillis() + RETIRED_MILLIS, departed ? old : null));
        }
        rebuildPattern();
    }

    /** Hides the player from everybody who sees them now, so the clients forget the old name / skin / UUID. */
    private List<Player> hideFromViewers(Player player) {
        final List<Player> viewers = new ArrayList<>();
        for (final Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.equals(player) || !viewer.canSee(player)) continue; // e.g. hidden by a duel: stays hidden
            viewers.add(viewer);
            viewer.hidePlayer(plugin, player);
        }
        return viewers;
    }

    private void showToViewers(Player player, List<Player> viewers) {
        if (!player.isOnline()) return;
        final me.pafias.pffa.duel.DuelManager duels = plugin.getSM() == null ? null : plugin.getSM().getDuelManager();
        for (final Player viewer : viewers) {
            if (!viewer.isOnline()) continue;
            // a duel may have started in the meantime: its isolation (one-way visibility) wins
            if (duels != null && !duels.shouldSee(viewer, player)) continue;
            viewer.showPlayer(plugin, player);
        }
    }

    /** The player's own client keeps its own tab entry: replace it so the new name and skin show for them too. */
    private void refreshSelf(Player player) {
        if (!packetsOk) return;
        try {
            final List<TextureProperty> properties = new ArrayList<>();
            for (final ProfileProperty property : player.getPlayerProfile().getProperties())
                properties.add(new TextureProperty(property.getName(), property.getValue(), property.getSignature()));
            // The REAL data: the packet listener rewrites it (or not) depending on the current disguise
            final UserProfile profile = new UserProfile(player.getUniqueId(), player.getName(), properties);
            final WrapperPlayServerPlayerInfoUpdate.PlayerInfo info = new WrapperPlayServerPlayerInfoUpdate.PlayerInfo(
                    profile, true, Math.max(0, player.getPing()),
                    SpigotConversionUtil.fromBukkitGameMode(player.getGameMode()), null, null);
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerPlayerInfoRemove(player.getUniqueId()));
            PacketEvents.getAPI().getPlayerManager().sendPacket(player, new WrapperPlayServerPlayerInfoUpdate(
                    EnumSet.of(
                            WrapperPlayServerPlayerInfoUpdate.Action.ADD_PLAYER,
                            WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LISTED,
                            WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_LATENCY,
                            WrapperPlayServerPlayerInfoUpdate.Action.UPDATE_GAME_MODE
                    ),
                    info
            ));
        } catch (Throwable t) {
            plugin.getLogger().warning("Disguise: could not refresh the player's own tab entry: " + t);
        }
    }

    // ------------------------------------------------------------------ TAB plugin (optional, via reflection)

    private void tab(Player player, boolean disguised, String fakeName) {
        if (Bukkit.getPluginManager().getPlugin("TAB") == null) return;
        try {
            final Class<?> apiClass = Class.forName("me.neznamy.tab.api.TabAPI");
            final Object api = apiClass.getMethod("getInstance").invoke(null);
            final Object tabPlayer = apiClass.getMethod("getPlayer", UUID.class).invoke(api, player.getUniqueId());
            if (tabPlayer == null) return;
            final Object tabList = call(api, "getTabListFormatManager");
            final Object nameTags = call(api, "getNameTagManager");
            final String empty = disguised ? "" : null; // "" = no rank prefix / suffix; null = back to normal
            if (tabList != null) {
                invoke(tabList, "setPrefix", tabPlayer, empty);
                invoke(tabList, "setSuffix", tabPlayer, empty);
                invoke(tabList, "setName", tabPlayer, disguised ? fakeName : null);
            }
            if (nameTags != null) {
                invoke(nameTags, "setPrefix", tabPlayer, empty);
                invoke(nameTags, "setSuffix", tabPlayer, empty);
            }
            // Sorting: the team name decides the tab order. A name starting with the highest character sorts
            // after every rank (owner, donors, players); disguised players are sorted by fake name among themselves.
            final Object sorting = call(api, "getSortingManager");
            if (sorting != null) {
                String team = null;
                if (disguised) {
                    team = "\uFFFF" + fakeName;
                    if (team.length() > 16) team = team.substring(0, 16);
                }
                invoke(sorting, "forceTeamName", tabPlayer, team);
            }
            if ((tabList == null || nameTags == null || sorting == null) && !tabWarned) {
                tabWarned = true;
                plugin.getLogger().warning("Disguise: this TAB version has no " + (tabList == null ? "tab list format API " : "")
                        + (nameTags == null ? "name tag API " : "") + (sorting == null ? "sorting API " : "")
                        + "- disguised players may keep their rank prefix / tab position.");
            }
        } catch (Throwable t) {
            // TAB API differs between versions: the packet listener hides the name anyway
            if (!tabWarned) {
                tabWarned = true;
                plugin.getLogger().warning("Disguise: could not use the TAB API (" + t + "). Rank prefix and tab order may show.");
            }
        }
    }

    private static Object call(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void invoke(Object target, String name, Object first, Object second) {
        for (final Method method : target.getClass().getMethods()) {
            if (!method.getName().equals(name) || method.getParameterCount() != 2) continue;
            if (!method.getParameterTypes()[0].isInstance(first)) continue;
            try {
                method.setAccessible(true);
                method.invoke(target, first, second);
            } catch (Throwable ignored) {
            }
            return;
        }
    }

}
