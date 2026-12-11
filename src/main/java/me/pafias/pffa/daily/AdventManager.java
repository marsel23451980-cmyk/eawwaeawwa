package me.pafias.pffa.daily;

import me.pafias.pffa.pFFA;
import me.pafias.pffa.rewards.Reward;
import me.pafias.pffa.rewards.RewardEditor;
import me.pafias.pffa.rewards.Rewards;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.pffa.ui.Ui;
import me.pafias.pffa.util.TimeUtil;
import me.pafias.pffa.util.YamlStore;
import me.pafias.putils.CC;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Advent calendar: /advent. Door N opens on start date + N - 1 days. Every door has its own rewards.
 * Edited in game with /advent admin. When the start date is changed a new calendar starts for everybody.
 * File: advent.yml
 */
public class AdventManager {

    public static final String ADMIN_PERMISSION = "ffa.advent.admin";
    private static final String PREFIX = "&c[Advent] &f";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH);

    private enum Status {OPENED, OPENABLE, LOCKED, MISSED}

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<Integer, List<Reward>> rewards = new HashMap<>();
    private boolean enabled = true;
    private LocalDate start;
    private int doors = 24;
    private boolean catchUp = true;

    public AdventManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "advent.yml", 30);
        load();
    }

    public void shutdown() {
        store.shutdown();
    }

    private ZoneId zone() {
        final DailyManager daily = plugin.getSM().getDailyManager();
        return daily == null ? ZoneId.systemDefault() : daily.zone();
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        rewards.clear();
        final ConfigurationSection cfg = store.cfg();
        if (store.isFresh()) {
            start = LocalDate.of(TimeUtil.today(zone()).getYear(), 12, 1);
            defaults();
            saveDefs();
            return;
        }
        enabled = cfg.getBoolean("settings.enabled", true);
        doors = Math.max(1, Math.min(DailyManager.MAX_CYCLE, cfg.getInt("settings.doors", 24)));
        catchUp = cfg.getBoolean("settings.catch_up", true);
        try {
            start = LocalDate.parse(cfg.getString("settings.start", ""));
        } catch (Exception ex) {
            start = LocalDate.of(TimeUtil.today(zone()).getYear(), 12, 1);
        }
        for (int door = 1; door <= DailyManager.MAX_CYCLE; door++) rewards.put(door, new ArrayList<>(Rewards.load(cfg, "rewards.door" + door)));
    }

    public void saveDefs() {
        final ConfigurationSection cfg = store.cfg();
        cfg.set("settings.enabled", enabled);
        cfg.set("settings.start", start.toString());
        cfg.set("settings.doors", doors);
        cfg.set("settings.catch_up", catchUp);
        for (int door = 1; door <= DailyManager.MAX_CYCLE; door++) Rewards.save(cfg, "rewards.door" + door, rewardsOf(door));
        store.markDirty();
    }

    private void defaults() {
        for (int door = 1; door <= DailyManager.MAX_CYCLE; door++) rewards.put(door, new ArrayList<>());
        for (int door = 1; door <= 24; door++) rewards.get(door).add(Reward.xp(25 + door * 5));
        rewards.get(6).add(new Reward(Reward.Type.KILLSOUND, "wither", 1));
        rewards.get(12).add(new Reward(Reward.Type.ANIMATION, "frost", 1));
        rewards.get(18).add(new Reward(Reward.Type.KILLSOUND, "melody", 1));
        rewards.get(24).add(new Reward(Reward.Type.ANIMATION, "phoenix", 1));
        rewards.get(24).add(Reward.xp(500));
    }

    public List<Reward> rewardsOf(int door) {
        return rewards.computeIfAbsent(door, ignored -> new ArrayList<>());
    }

    // ------------------------------------------------------------------ doors

    private List<Integer> opened(UUID uuid) {
        return store.cfg().getIntegerList("players." + uuid + "." + start + ".opened");
    }

    private Status statusOf(UUID uuid, int door) {
        if (opened(uuid).contains(door)) return Status.OPENED;
        final LocalDate opens = start.plusDays(door - 1L);
        final LocalDate today = TimeUtil.today(zone());
        if (today.isBefore(opens)) return Status.LOCKED;
        if (!catchUp && today.isAfter(opens)) return Status.MISSED;
        return Status.OPENABLE;
    }

    /** @return null on success, otherwise the error */
    public String open(Player player, int door) {
        if (!enabled) return "The advent calendar is closed.";
        final Status status = statusOf(player.getUniqueId(), door);
        if (status == Status.OPENED) return "You opened this door already.";
        if (status == Status.LOCKED) return "This door opens on " + DAY.format(start.plusDays(door - 1L)) + ".";
        if (status == Status.MISSED) return "You missed this door.";
        final List<Integer> list = new ArrayList<>(opened(player.getUniqueId()));
        list.add(door);
        store.cfg().set("players." + player.getUniqueId() + "." + start + ".opened", list);
        store.markDirty();
        player.sendMessage(CC.t(PREFIX + "You opened door &e" + door + "&f!"));
        Rewards.giveAll(player, rewardsOf(door), PREFIX);
        player.playSound(player.getLocation(), Sound.BLOCK_CHEST_OPEN, 1f, 1f);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
        return null;
    }

    public int openableCount(Player player) {
        int count = 0;
        for (int door = 1; door <= doors; door++) if (statusOf(player.getUniqueId(), door) == Status.OPENABLE) count++;
        return count;
    }

    // ------------------------------------------------------------------ player menu

    private static int rows(int doors) {
        return Math.min(6, (doors + 6) / 7 + 2);
    }

    public void openMenu(Player player) {
        final UUID uuid = player.getUniqueId();
        final Menu menu = new Menu("&8Advent calendar", rows(doors));
        final int openable = openableCount(player);
        menu.set(4, Items.of(Material.SPRUCE_SAPLING, "&c&lAdvent calendar", "&7Opens on &f" + DAY.format(start),
                openable > 0 ? "&eYou can open &f" + openable + " &edoor(s)!" : "&7Nothing to open right now.",
                catchUp ? "&7You can open missed doors later." : "&7Missed doors stay closed."));
        for (int i = 0; i < doors; i++) {
            final int door = i + 1;
            final Status status = statusOf(uuid, door);
            final List<String> lore = new ArrayList<>();
            lore.add("&7Opens on &f" + DAY.format(start.plusDays(i)));
            lore.add("");
            if (status == Status.LOCKED) {
                lore.add("&7Rewards: &8???");
                lore.add("");
                lore.add("&cLocked");
            } else {
                lore.add("&7Rewards:");
                lore.addAll(Rewards.describeAll(rewardsOf(door)));
                lore.add("");
                lore.add(switch (status) {
                    case OPENED -> "&a&lOPENED";
                    case OPENABLE -> "&e&lClick to open!";
                    default -> "&cMissed";
                });
            }
            final Material material = switch (status) {
                case OPENED -> Material.LIME_STAINED_GLASS_PANE;
                case OPENABLE -> Material.CHEST;
                case MISSED -> Material.GRAY_STAINED_GLASS_PANE;
                default -> Material.RED_STAINED_GLASS_PANE;
            };
            final var item = Items.amount(Items.of(material, "&cDoor " + door, lore), door);
            menu.set(Items.grid(i, 7, 1), status == Status.OPENABLE ? Items.glow(item) : item, c -> {
                final String error = open(c.player(), door);
                if (error != null) c.player().sendMessage(CC.t("&c" + error));
                openMenu(c.player());
            });
        }
        final int last = menu.size() - 9;
        menu.set(last, Items.of(Material.NETHER_STAR, "&eRewards hub"), c -> c.player().performCommand("rewards"));
        if (player.hasPermission(ADMIN_PERMISSION))
            menu.set(last + 8, Items.of(Material.COMMAND_BLOCK, "&c&lAdmin panel"), c -> openAdmin(c.player()));
        menu.fillEmpty().open(player);
    }

    // ------------------------------------------------------------------ admin panel

    public void openAdmin(Player player) {
        final Menu menu = new Menu("&8Advent admin", rows(doors));
        menu.set(1, Items.of(enabled ? Material.LIME_DYE : Material.RED_DYE, "&eCalendar: " + (enabled ? "&aOPEN" : "&cCLOSED"),
                "", "&eClick to toggle"), c -> {
            enabled = !enabled;
            saveDefs();
            openAdmin(c.player());
        });
        menu.set(3, Items.of(Material.CLOCK, "&eStart date: &f" + start, "&7Door 1 opens on this day.",
                "&cChanging it starts a NEW calendar", "&cfor everybody.", "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Start date as yyyy-mm-dd (e.g. 2026-12-01):", text -> {
                    try {
                        start = LocalDate.parse(text.trim());
                        saveDefs();
                    } catch (Exception ex) {
                        c.player().sendMessage(CC.t("&cThat is not a date. Use yyyy-mm-dd."));
                    }
                    openAdmin(c.player());
                }, () -> openAdmin(c.player())));
        menu.set(5, Items.of(Material.COMPARATOR, "&eDoors: &f" + doors, "", "&eLeft-click: &7+1", "&eRight-click: &7-1"), c -> {
            doors = Math.max(1, Math.min(DailyManager.MAX_CYCLE, doors + (c.left() ? 1 : -1)));
            saveDefs();
            openAdmin(c.player());
        });
        menu.set(7, Items.of(catchUp ? Material.LIME_DYE : Material.RED_DYE, "&eOpen missed doors later: " + (catchUp ? "&aYES" : "&cNO"),
                "", "&eClick to toggle"), c -> {
            catchUp = !catchUp;
            saveDefs();
            openAdmin(c.player());
        });
        for (int i = 0; i < doors; i++) {
            final int door = i + 1;
            final List<String> lore = new ArrayList<>(Rewards.describeAll(rewardsOf(door)));
            lore.add("");
            lore.add("&eClick to edit the rewards");
            menu.set(Items.grid(i, 7, 1), Items.amount(Items.of(Material.CHEST, "&cDoor " + door, lore), door), c ->
                    RewardEditor.open(c.player(), "&8Door " + door + " rewards", rewardsOf(door), this::saveDefs, () -> openAdmin(c.player())));
        }
        menu.set(menu.size() - 9, Items.back(), c -> openMenu(c.player()));
        menu.fillEmpty().open(player);
    }
}
