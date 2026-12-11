package me.pafias.pffa.boards;

import me.pafias.pffa.commands.subcommands.LeaderboardCommand.Statistic;
import me.pafias.pffa.disguise.DisguiseManager;
import me.pafias.pffa.guilds.Guild;
import me.pafias.pffa.guilds.GuildManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.objects.UserData;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.pffa.ui.Ui;
import me.pafias.pffa.util.YamlStore;
import me.pafias.putils.BukkitPlayerManager;
import me.pafias.putils.CC;
import me.pafias.putils.MojangPlayer;
import me.pafias.putils.MojangUtils;
import me.pafias.putils.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Hologram leaderboards for the spawn: /boards. A board is one text display that shows the top N players
 * (kills, deaths, best killstreak) or guilds (kills, war wins). Everything is configurable in game
 * (/boards admin): type, title, line format, number of entries, size, refresh time, background.
 * The holograms are not saved in the world (they are respawned from boards.yml), so they never pile up.
 * File: boards.yml
 */
public class BoardManager {

    public static final String ADMIN_PERMISSION = "ffa.boards.admin";
    private static final String PREFIX = "&6[Boards] &f";
    private static final String TAG = "pffa_board";
    private static final String[] RANK_COLORS = {"&6", "&f", "&c"};

    public enum Type {
        KILLS("Player kills", "&6&lTop Kills", Statistic.KILLS),
        DEATHS("Player deaths", "&c&lTop Deaths", Statistic.DEATHS),
        KILLSTREAK("Best killstreak", "&e&lTop Killstreaks", Statistic.KILLSTREAK),
        GUILD_KILLS("Guild kills", "&b&lTop Guilds", null),
        GUILD_WARWINS("Guild war wins", "&c&lTop Guild Wars", null);

        private final String title;
        private final String defaultTitle;
        private final Statistic statistic;

        Type(String title, String defaultTitle, Statistic statistic) {
            this.title = title;
            this.defaultTitle = defaultTitle;
            this.statistic = statistic;
        }

        public String title() {
            return title;
        }
    }

    public static final class Board {
        public final String id;
        public Type type;
        public String world;
        public double x, y, z;
        public String title;
        public String format = "%rankcolor%#%rank% &b%name% &8- &d%value%";
        public int entries = 10;
        public int refreshSeconds = 30;
        public double scale = 1.0;
        public boolean background = true;
        public boolean shadow = false;

        transient TextDisplay entity;
        transient long lastUpdate;
        transient String lastText = "";

        Board(String id, Type type) {
            this.id = id;
            this.type = type;
            this.title = type.defaultTitle;
        }
    }

    private record Row(UUID uuid, String name, int value) {
    }

    private record Cached(long time, List<Row> rows) {
    }

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<String, Board> boards = new LinkedHashMap<>();
    private final Map<Statistic, Cached> cache = new EnumMap<>(Statistic.class);
    private final java.util.Set<Statistic> inFlight = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private BukkitTask task;

    public BoardManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "boards.yml", 30);
        load();
        removeStrayDisplays();
        task = Tasks.runRepeatingSync(40L, 20L, this::tick);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (Board board : boards.values()) removeEntity(board);
        removeStrayDisplays();
        store.shutdown();
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        boards.clear();
        final ConfigurationSection section = store.cfg().getConfigurationSection("boards");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            final ConfigurationSection s = section.getConfigurationSection(id);
            if (s == null) continue;
            Type type;
            try {
                type = Type.valueOf(s.getString("type", "KILLS").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                type = Type.KILLS;
            }
            final Board board = new Board(id, type);
            board.world = s.getString("world", "world");
            board.x = s.getDouble("x");
            board.y = s.getDouble("y");
            board.z = s.getDouble("z");
            board.title = s.getString("title", type.defaultTitle);
            board.format = s.getString("format", board.format);
            board.entries = Math.max(1, Math.min(15, s.getInt("entries", 10)));
            board.refreshSeconds = Math.max(5, s.getInt("refresh_seconds", 30));
            board.scale = Math.max(0.5, Math.min(4.0, s.getDouble("scale", 1.0)));
            board.background = s.getBoolean("background", true);
            board.shadow = s.getBoolean("shadow", false);
            boards.put(id, board);
        }
    }

    private void save() {
        store.cfg().set("boards", null);
        for (Board b : boards.values()) {
            final String path = "boards." + b.id;
            store.cfg().set(path + ".type", b.type.name());
            store.cfg().set(path + ".world", b.world);
            store.cfg().set(path + ".x", b.x);
            store.cfg().set(path + ".y", b.y);
            store.cfg().set(path + ".z", b.z);
            store.cfg().set(path + ".title", b.title);
            store.cfg().set(path + ".format", b.format);
            store.cfg().set(path + ".entries", b.entries);
            store.cfg().set(path + ".refresh_seconds", b.refreshSeconds);
            store.cfg().set(path + ".scale", b.scale);
            store.cfg().set(path + ".background", b.background);
            store.cfg().set(path + ".shadow", b.shadow);
        }
        store.markDirty();
    }

    // ------------------------------------------------------------------ access

    public List<Board> all() {
        return new ArrayList<>(boards.values());
    }

    public Board get(String id) {
        return id == null ? null : boards.get(id.toLowerCase(Locale.ROOT));
    }

    public Board create(String id, Type type, Location at) {
        id = id.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{1,24}") || boards.containsKey(id) || at.getWorld() == null) return null;
        final Board board = new Board(id, type);
        place(board, at);
        boards.put(id, board);
        save();
        return board;
    }

    public void delete(Board board) {
        removeEntity(board);
        boards.remove(board.id);
        save();
    }

    public void place(Board board, Location at) {
        board.world = at.getWorld().getName();
        board.x = at.getX();
        board.y = at.getY();
        board.z = at.getZ();
        changed(board);
    }

    /** Call after changing a board: rebuilds the hologram. */
    public void changed(Board board) {
        removeEntity(board);
        board.lastUpdate = 0;
        save();
    }

    public void refreshNow(Board board) {
        board.lastUpdate = 0;
        cache.clear();
    }

    public Location locationOf(Board board) {
        final World world = Bukkit.getWorld(board.world);
        return world == null ? null : new Location(world, board.x, board.y, board.z);
    }

    // ------------------------------------------------------------------ display entities

    private double height(Board board) {
        return (board.entries + 2) * 0.27 * board.scale;
    }

    private void removeEntity(Board board) {
        if (board.entity != null) {
            try {
                board.entity.remove();
            } catch (Throwable ignored) {
                // already gone
            }
        }
        board.entity = null;
    }

    private void removeStrayDisplays() {
        for (World world : Bukkit.getWorlds())
            for (TextDisplay display : world.getEntitiesByClass(TextDisplay.class))
                if (display.getScoreboardTags().contains(TAG)) display.remove();
    }

    private void ensureEntity(Board board) {
        if (board.entity != null && board.entity.isValid()) return;
        board.entity = null;
        final Location base = locationOf(board);
        if (base == null || !base.getWorld().isChunkLoaded(base.getBlockX() >> 4, base.getBlockZ() >> 4)) return;
        final Location at = base.clone().add(0, height(board) / 2.0, 0);
        for (Entity entity : base.getWorld().getNearbyEntities(at, 2, 6, 2))
            if (entity instanceof TextDisplay old && old.getScoreboardTags().contains(TAG + ":" + board.id)) old.remove();
        board.entity = base.getWorld().spawn(at, TextDisplay.class, display -> {
            display.setPersistent(false);
            display.addScoreboardTag(TAG);
            display.addScoreboardTag(TAG + ":" + board.id);
            display.setBillboard(Display.Billboard.CENTER);
            display.setAlignment(TextDisplay.TextAlignment.CENTER);
            display.setShadowed(board.shadow);
            display.setSeeThrough(false);
            if (board.background) {
                display.setDefaultBackground(true);
            } else {
                display.setDefaultBackground(false);
                display.setBackgroundColor(Color.fromARGB(0, 0, 0, 0));
            }
            final float s = (float) board.scale;
            display.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(s, s, s), new AxisAngle4f()));
            display.text(CC.a(board.lastText.isEmpty() ? board.title + "\n&7Loading..." : board.lastText));
        });
    }

    private void tick() {
        final long now = System.currentTimeMillis();
        for (Board board : boards.values()) {
            ensureEntity(board);
            if (board.entity == null) continue;
            if (now - board.lastUpdate >= board.refreshSeconds * 1000L) update(board);
        }
    }

    private void update(Board board) {
        if (board.type.statistic == null) {
            apply(board, guildRows(board));
            return;
        }
        final Statistic statistic = board.type.statistic;
        final Cached cached = cache.get(statistic);
        if (cached != null && System.currentTimeMillis() - cached.time() < 15_000L) {
            apply(board, mergeOnline(statistic, cached.rows(), board.entries));
            return;
        }
        if (!inFlight.add(statistic)) return; // already being fetched, the next tick will use it
        final int limit = Math.max(15, board.entries);
        Tasks.runAsync(() -> {
            try {
                final List<UserData> data = plugin.getSM().getUserDataStorage().getTopStatistic(statistic, limit);
                final List<Row> rows = new ArrayList<>();
                for (UserData d : data) {
                    final int value = switch (statistic) {
                        case KILLS -> d.getFfaData().getKills();
                        case DEATHS -> d.getFfaData().getDeaths();
                        case KILLSTREAK -> d.getFfaData().getKillstreak();
                    };
                    String name = "Unknown";
                    final OfflinePlayer offline = BukkitPlayerManager.getOfflinePlayerByUUID(d.getUniqueId(), false);
                    if (offline != null && offline.getName() != null) {
                        name = offline.getName();
                    } else {
                        final MojangPlayer mojang = MojangUtils.getMojangPlayer(d.getUniqueId());
                        if (mojang != null) name = mojang.getName();
                    }
                    rows.add(new Row(d.getUniqueId(), name, value));
                }
                Tasks.runSync(() -> {
                    cache.put(statistic, new Cached(System.currentTimeMillis(), rows));
                    inFlight.remove(statistic);
                });
            } catch (Throwable t) {
                inFlight.remove(statistic);
                plugin.getLogger().warning("Could not fetch the leaderboard data: " + t.getMessage());
            }
        });
    }

    /** The database is only saved every few minutes: online players are taken from memory so the board is live. */
    private List<Row> mergeOnline(Statistic statistic, List<Row> stored, int limit) {
        final Map<UUID, Row> merged = new LinkedHashMap<>();
        for (Row row : stored) merged.put(row.uuid(), row);
        for (Player player : Bukkit.getOnlinePlayers()) {
            final User user = plugin.getSM().getUserManager().getUser(player);
            if (user == null) continue;
            final int value = switch (statistic) {
                case KILLS -> user.getKills();
                case DEATHS -> user.getDeaths();
                case KILLSTREAK -> user.getBestKillstreak();
            };
            merged.put(player.getUniqueId(), new Row(player.getUniqueId(), player.getName(), value));
        }
        final boolean hideDisguised = plugin.getConfig().getBoolean("disguise.hide_from_leaderboard", false);
        final List<Row> rows = new ArrayList<>();
        for (Row row : merged.values()) {
            if (row.value() <= 0) continue;
            final String shown = DisguiseManager.nameOf(row.uuid(), row.name());
            if (hideDisguised && !shown.equals(row.name())) continue;
            rows.add(new Row(row.uuid(), shown, row.value()));
        }
        rows.sort(Comparator.comparingInt(Row::value).reversed());
        return rows.size() > limit ? rows.subList(0, limit) : rows;
    }

    private List<Row> guildRows(Board board) {
        final GuildManager gm = plugin.getSM().getGuildManager();
        final var wars = plugin.getSM().getGuildWarManager();
        final List<Row> rows = new ArrayList<>();
        if (gm == null) return rows;
        for (Guild g : gm.getGuilds()) {
            final int value = board.type == Type.GUILD_KILLS ? g.getKills() : wars == null ? 0 : wars.stat(g.getId(), "wins");
            if (value > 0) rows.add(new Row(null, "&" + g.getColor() + g.getName(), value));
        }
        rows.sort(Comparator.comparingInt(Row::value).reversed());
        return rows.size() > board.entries ? rows.subList(0, board.entries) : rows;
    }

    private void apply(Board board, List<Row> rows) {
        final StringBuilder text = new StringBuilder(board.title);
        text.append("\n&8\u2014\u2014\u2014\u2014\u2014\u2014\u2014\u2014");
        for (int i = 0; i < board.entries; i++) {
            text.append('\n');
            if (i < rows.size()) {
                final Row row = rows.get(i);
                text.append(board.format
                        .replace("%rankcolor%", i < RANK_COLORS.length ? RANK_COLORS[i] : "&7")
                        .replace("%rank%", String.valueOf(i + 1))
                        .replace("%name%", row.name())
                        .replace("%value%", String.valueOf(row.value())));
            } else {
                text.append("&8#").append(i + 1).append(" &7-");
            }
        }
        board.lastText = text.toString();
        board.lastUpdate = System.currentTimeMillis();
        if (board.entity != null && board.entity.isValid()) board.entity.text(CC.a(board.lastText));
    }

    // ------------------------------------------------------------------ admin panel

    public void openAdmin(Player player, int page) {
        final List<Board> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Leaderboards &7(" + (current + 1) + "/" + pages + ")", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final Board board = list.get(index);
            menu.set(i, Items.of(Material.OAK_SIGN, "&e" + board.id, "&7Type: &f" + board.type.title(),
                    "&7World: &f" + board.world, "&7At: &f" + (int) board.x + " " + (int) board.y + " " + (int) board.z,
                    "&7Entries: &f" + board.entries, "", "&eClick to edit"), c -> openEdit(c.player(), board));
        }
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openAdmin(c.player(), current - 1));
        menu.set(49, Items.of(Material.EMERALD, "&a&lNew board here", "&7Created where you stand."), c ->
                Ui.prompt(c.player(), "Id of the new board (letters, numbers, _ -):", text -> {
                    final Board created = create(text, Type.KILLS, c.player().getLocation());
                    if (created == null) {
                        c.player().sendMessage(CC.t("&cInvalid id or it exists already."));
                        openAdmin(c.player(), current);
                        return;
                    }
                    c.player().sendMessage(CC.t(PREFIX + "Board created. Choose its type."));
                    openEdit(c.player(), created);
                }, () -> openAdmin(c.player(), current)));
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openAdmin(c.player(), current + 1));
        menu.fillEmpty().open(player);
    }

    private void openEdit(Player player, Board board) {
        final Menu menu = new Menu("&8Board: " + board.id, 4);
        final Runnable again = () -> openEdit(player, board);
        menu.set(10, Items.of(Material.COMPARATOR, "&eType: &f" + board.type.title(), "", "&eClick for the next type"), c -> {
            board.type = Type.values()[(board.type.ordinal() + 1) % Type.values().length];
            board.title = board.type.defaultTitle;
            cache.clear();
            changed(board);
            again.run();
        });
        menu.set(11, Items.of(Material.NAME_TAG, "&eTitle", "&7" + board.title, "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New title (colour codes with &):", text -> {
                    board.title = text;
                    changed(board);
                    again.run();
                }, again));
        menu.set(12, Items.of(Material.PAPER, "&eLine format", "&7" + board.format, "",
                "&7%rank% %rankcolor% %name% %value%", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New line format. Use %rank% %rankcolor% %name% %value%:", text -> {
                    board.format = text;
                    changed(board);
                    again.run();
                }, again));
        menu.set(13, Items.of(Material.LADDER, "&eEntries: &f" + board.entries, "&7Lines shown (1-15).", "", "&eLeft: &7+1  &eRight: &7-1"), c -> {
            board.entries = Math.max(1, Math.min(15, board.entries + (c.left() ? 1 : -1)));
            changed(board);
            again.run();
        });
        menu.set(14, Items.of(Material.CLOCK, "&eRefresh: &f" + board.refreshSeconds + "s", "", "&eLeft: &7+5s  &eRight: &7-5s"), c -> {
            board.refreshSeconds = Math.max(5, Math.min(600, board.refreshSeconds + (c.left() ? 5 : -5)));
            save();
            again.run();
        });
        menu.set(15, Items.of(Material.SPYGLASS, "&eSize: &f" + String.format(Locale.ROOT, "%.2f", board.scale),
                "", "&eLeft: &7+0.25  &eRight: &7-0.25"), c -> {
            board.scale = Math.max(0.5, Math.min(4.0, board.scale + (c.left() ? 0.25 : -0.25)));
            changed(board);
            again.run();
        });
        menu.set(16, Items.of(board.background ? Material.BLACK_CONCRETE : Material.GLASS, "&eBackground: " + (board.background ? "&aON" : "&cOFF"),
                "", "&eClick to toggle"), c -> {
            board.background = !board.background;
            changed(board);
            again.run();
        });
        menu.set(19, Items.of(Material.INK_SAC, "&eText shadow: " + (board.shadow ? "&aON" : "&cOFF"), "", "&eClick to toggle"), c -> {
            board.shadow = !board.shadow;
            changed(board);
            again.run();
        });
        menu.set(20, Items.of(Material.ENDER_PEARL, "&eMove here", "&7To where you stand now."), c -> {
            place(board, c.player().getLocation());
            c.player().sendMessage(CC.t(PREFIX + "Moved."));
            again.run();
        });
        menu.set(21, Items.of(Material.COMPASS, "&eTeleport to it"), c -> {
            final Location at = locationOf(board);
            if (at == null) c.player().sendMessage(CC.t("&cThe world is not loaded."));
            else c.player().teleport(at);
        });
        menu.set(22, Items.of(Material.SLIME_BALL, "&eRefresh now"), c -> {
            refreshNow(board);
            c.player().sendMessage(CC.t(PREFIX + "Refreshing..."));
        });
        menu.set(24, Items.of(Material.TNT, "&c&lDelete board"), c ->
                Ui.confirm(c.player(), "&8Delete " + board.id + "?", "Delete " + board.id, () -> {
                    delete(board);
                    openAdmin(c.player(), 0);
                }, again));
        menu.set(27, Items.back(), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }
}
