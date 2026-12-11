package me.pafias.pffa.quests;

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
import me.pafias.putils.Tasks;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Daily and weekly quests: /quests. Every period a few quests are picked for everybody (the same for all players),
 * progress is counted per player and the rewards (usually battle pass XP) are claimed in the menu.
 * Everything is edited in game with /quests admin. File: quests.yml
 */
public class QuestManager {

    public static final String ADMIN_PERMISSION = "ffa.quests.admin";
    private static final String PREFIX = "&6[Quests] &f";
    private static final int MAX_ACTIVE = 7;

    public enum Period {
        DAILY("Daily", Material.CLOCK),
        WEEKLY("Weekly", Material.CLOCK);

        private final String title;
        private final Material icon;

        Period(String title, Material icon) {
            this.title = title;
            this.icon = icon;
        }

        public String key() {
            return name().toLowerCase(Locale.ROOT);
        }

        public String title() {
            return title;
        }
    }

    public enum Objective {
        KILLS("Kills", Material.IRON_SWORD),
        KILLSTREAK("Killstreak in one life", Material.BLAZE_POWDER),
        DUEL_WINS("Duel wins", Material.DIAMOND_SWORD),
        STREAK_KILLS("Kill players that have a killstreak", Material.GOLDEN_SWORD),
        PLAY_MINUTES("Minutes online", Material.CLOCK);

        private final String title;
        private final Material icon;

        Objective(String title, Material icon) {
            this.title = title;
            this.icon = icon;
        }

        public String title() {
            return title;
        }
    }

    public static final class Quest {
        public final String id;
        public String name;
        public Period period;
        public Objective objective;
        public int target;
        /** STREAK_KILLS: the minimum killstreak of the victim */
        public int param;
        public Material icon;
        public boolean enabled = true;
        public final List<Reward> rewards = new ArrayList<>();

        Quest(String id, String name, Period period, Objective objective, int target, int param) {
            this.id = id;
            this.name = name;
            this.period = period;
            this.objective = objective;
            this.target = target;
            this.param = param;
            this.icon = objective.icon;
        }
    }

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<String, Quest> quests = new LinkedHashMap<>();
    private final List<BukkitTask> tasks = new ArrayList<>();
    private int dailyCount = 3;
    private int weeklyCount = 3;
    private String timezone = "";
    private ZoneId zone = ZoneId.systemDefault();

    public QuestManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "quests.yml", 30);
        load();
        ensureCurrent(false);
        tasks.add(Tasks.runRepeatingSync(30 * 20L, 30 * 20L, () -> ensureCurrent(true)));
        tasks.add(Tasks.runRepeatingSync(60 * 20L, 60 * 20L, () -> {
            for (Player player : Bukkit.getOnlinePlayers())
                if (!player.hasMetadata("NPC")) progress(player, Objective.PLAY_MINUTES, 1, false, null);
        }));
    }

    public void shutdown() {
        for (BukkitTask task : tasks) task.cancel();
        tasks.clear();
        store.shutdown();
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        quests.clear();
        final ConfigurationSection cfg = store.cfg();
        if (store.isFresh()) {
            defaults();
            saveDefs();
            return;
        }
        dailyCount = cfg.getInt("settings.daily_count", 3);
        weeklyCount = cfg.getInt("settings.weekly_count", 3);
        timezone = cfg.getString("settings.timezone", "");
        zone = TimeUtil.zone(timezone);
        final ConfigurationSection section = cfg.getConfigurationSection("quests");
        if (section == null) return;
        for (String id : section.getKeys(false)) {
            final ConfigurationSection s = section.getConfigurationSection(id);
            if (s == null) continue;
            Period period;
            Objective objective;
            try {
                period = Period.valueOf(s.getString("period", "DAILY").toUpperCase(Locale.ROOT));
                objective = Objective.valueOf(s.getString("objective", "KILLS").toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException ex) {
                continue;
            }
            final Quest quest = new Quest(id, s.getString("name", "&f" + id), period, objective,
                    Math.max(1, s.getInt("target", 1)), Math.max(0, s.getInt("param", 0)));
            quest.icon = Items.material(s.getString("icon"), objective.icon);
            quest.enabled = s.getBoolean("enabled", true);
            quest.rewards.addAll(Rewards.load(s, "rewards"));
            quests.put(id, quest);
        }
    }

    public void saveDefs() {
        final ConfigurationSection cfg = store.cfg();
        cfg.set("settings.daily_count", dailyCount);
        cfg.set("settings.weekly_count", weeklyCount);
        cfg.set("settings.timezone", timezone);
        cfg.set("quests", null);
        for (Quest q : quests.values()) {
            final String path = "quests." + q.id;
            cfg.set(path + ".name", q.name);
            cfg.set(path + ".period", q.period.name());
            cfg.set(path + ".objective", q.objective.name());
            cfg.set(path + ".target", q.target);
            cfg.set(path + ".param", q.param);
            cfg.set(path + ".icon", q.icon.name());
            cfg.set(path + ".enabled", q.enabled);
            Rewards.save(cfg, path + ".rewards", q.rewards);
        }
        store.markDirty();
    }

    private void def(String id, String name, Period period, Objective objective, int target, int param, int xp) {
        final Quest quest = new Quest(id, name, period, objective, target, param);
        quest.rewards.add(Reward.xp(xp));
        quests.put(id, quest);
    }

    private void defaults() {
        def("d_kills", "&aHunter", Period.DAILY, Objective.KILLS, 10, 0, 50);
        def("d_streak", "&aOn fire", Period.DAILY, Objective.KILLSTREAK, 5, 0, 75);
        def("d_duels", "&aDuellist", Period.DAILY, Objective.DUEL_WINS, 2, 0, 60);
        def("d_breaker", "&aStreak breaker", Period.DAILY, Objective.STREAK_KILLS, 3, 5, 100);
        def("d_play", "&aRegular", Period.DAILY, Objective.PLAY_MINUTES, 30, 0, 40);
        def("w_kills", "&6Slaughter", Period.WEEKLY, Objective.KILLS, 100, 0, 300);
        def("w_streak", "&6Unstoppable", Period.WEEKLY, Objective.KILLSTREAK, 10, 0, 400);
        def("w_duels", "&6Champion", Period.WEEKLY, Objective.DUEL_WINS, 10, 0, 350);
        def("w_breaker", "&6Streak crusher", Period.WEEKLY, Objective.STREAK_KILLS, 10, 5, 450);
        def("w_play", "&6Dedicated", Period.WEEKLY, Objective.PLAY_MINUTES, 300, 0, 250);
    }

    // ------------------------------------------------------------------ definitions

    public List<Quest> all() {
        return new ArrayList<>(quests.values());
    }

    public Quest get(String id) {
        return id == null ? null : quests.get(id.toLowerCase(Locale.ROOT));
    }

    public Quest create(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{1,24}") || quests.containsKey(id)) return null;
        final Quest quest = new Quest(id, "&f" + Items.pretty(id), Period.DAILY, Objective.KILLS, 10, 0);
        quest.rewards.add(Reward.xp(50));
        quests.put(id, quest);
        saveDefs();
        return quest;
    }

    public boolean delete(String id) {
        if (quests.remove(id.toLowerCase(Locale.ROOT)) == null) return false;
        saveDefs();
        return true;
    }

    public static String describe(Quest q) {
        return switch (q.objective) {
            case KILLS -> "Kill " + q.target + " players";
            case KILLSTREAK -> "Reach a killstreak of " + q.target;
            case DUEL_WINS -> "Win " + q.target + " duels";
            case STREAK_KILLS -> "Kill " + q.target + " players that have a killstreak of " + q.param + "+";
            case PLAY_MINUTES -> "Play for " + q.target + " minutes";
        };
    }

    // ------------------------------------------------------------------ periods

    private String currentKey(Period period) {
        final var today = TimeUtil.today(zone);
        return period == Period.DAILY ? today.toString() : TimeUtil.weekKey(today);
    }

    private void ensureCurrent(boolean announce) {
        boolean changed = false;
        for (Period period : Period.values()) {
            final String key = currentKey(period);
            if (key.equals(store.cfg().getString("state." + period.key() + ".key"))) continue;
            select(period, key, new Random((key + period.name()).hashCode()));
            changed = true;
        }
        if (changed && announce)
            for (Player player : Bukkit.getOnlinePlayers())
                player.sendMessage(CC.t(PREFIX + "&eNew quests are available! &7/quests"));
    }

    private void select(Period period, String key, Random random) {
        final int count = period == Period.DAILY ? dailyCount : weeklyCount;
        final List<Quest> pool = new ArrayList<>();
        for (Quest quest : quests.values()) if (quest.enabled && quest.period == period) pool.add(quest);
        List<Quest> picked = pool;
        if (count > 0 && count < pool.size()) {
            final List<Quest> shuffled = new ArrayList<>(pool);
            Collections.shuffle(shuffled, random);
            picked = shuffled.subList(0, count);
        }
        final List<String> ids = new ArrayList<>();
        for (Quest quest : pool) if (picked.contains(quest)) ids.add(quest.id); // keep the order of the definitions
        store.cfg().set("state." + period.key() + ".key", key);
        store.cfg().set("state." + period.key() + ".ids", ids);
        store.markDirty();
    }

    /** Picks new quests for the current period right now (admin). */
    public void reroll(Period period) {
        select(period, currentKey(period), new Random());
    }

    public List<Quest> active(Period period) {
        final List<Quest> list = new ArrayList<>();
        for (String id : store.cfg().getStringList("state." + period.key() + ".ids")) {
            final Quest quest = quests.get(id);
            if (quest != null && quest.enabled && quest.period == period && list.size() < MAX_ACTIVE) list.add(quest);
        }
        return list;
    }

    private long secondsLeft(Period period) {
        return period == Period.DAILY ? TimeUtil.secondsUntilTomorrow(zone) : TimeUtil.secondsUntilNextWeek(zone);
    }

    // ------------------------------------------------------------------ progress

    private ConfigurationSection sec(UUID uuid, Period period) {
        final String path = "players." + uuid + "." + period.key();
        final String key = currentKey(period);
        ConfigurationSection section = store.cfg().getConfigurationSection(path);
        if (section == null || !key.equals(section.getString("key"))) {
            store.cfg().set(path, null);
            section = store.cfg().createSection(path);
            section.set("key", key);
            store.markDirty();
        }
        return section;
    }

    public int progressOf(UUID uuid, Quest quest) {
        return sec(uuid, quest.period).getInt("progress." + quest.id, 0);
    }

    public boolean isClaimed(UUID uuid, Quest quest) {
        return sec(uuid, quest.period).getStringList("claimed").contains(quest.id);
    }

    private void progress(Player player, Objective objective, int value, boolean absolute, Predicate<Quest> filter) {
        for (Period period : Period.values()) {
            for (Quest quest : active(period)) {
                if (quest.objective != objective || (filter != null && !filter.test(quest))) continue;
                final ConfigurationSection section = sec(player.getUniqueId(), period);
                final int old = section.getInt("progress." + quest.id, 0);
                if (old >= quest.target) continue;
                final int updated = Math.min(quest.target, absolute ? Math.max(old, value) : old + value);
                if (updated == old) continue;
                section.set("progress." + quest.id, updated);
                store.markDirty();
                if (updated >= quest.target) {
                    player.sendMessage(CC.t(PREFIX + "Quest completed: " + quest.name + " &7- claim your reward with &f/quests"));
                    player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
                }
            }
        }
    }

    /** @param victimStreak the killstreak the victim had when he died */
    public void onKill(Player killer, int killerStreak, int victimStreak) {
        progress(killer, Objective.KILLS, 1, false, null);
        progress(killer, Objective.KILLSTREAK, killerStreak, true, null);
        progress(killer, Objective.STREAK_KILLS, 1, false, quest -> victimStreak >= quest.param);
    }

    public void onDuelWin(Player winner) {
        progress(winner, Objective.DUEL_WINS, 1, false, null);
    }

    // ------------------------------------------------------------------ claiming

    /** @return null on success, otherwise the error */
    public String claim(Player player, Quest quest) {
        if (!active(quest.period).contains(quest)) return "This quest is not active any more.";
        if (isClaimed(player.getUniqueId(), quest)) return "You already claimed this reward.";
        if (progressOf(player.getUniqueId(), quest) < quest.target) return "This quest is not finished yet.";
        final ConfigurationSection section = sec(player.getUniqueId(), quest.period);
        final List<String> claimed = new ArrayList<>(section.getStringList("claimed"));
        claimed.add(quest.id);
        section.set("claimed", claimed);
        store.markDirty();
        Rewards.giveAll(player, quest.rewards, PREFIX);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1.2f);
        final var achievements = plugin.getSM().getAchievementManager();
        if (achievements != null) achievements.onQuestClaimed(player);
        return null;
    }

    public int claimAll(Player player) {
        int count = 0;
        for (Period period : Period.values())
            for (Quest quest : active(period))
                if (claim(player, quest) == null) count++;
        return count;
    }

    public int claimableCount(Player player) {
        int count = 0;
        for (Period period : Period.values())
            for (Quest quest : active(period))
                if (!isClaimed(player.getUniqueId(), quest) && progressOf(player.getUniqueId(), quest) >= quest.target) count++;
        return count;
    }

    // ------------------------------------------------------------------ player menu

    private org.bukkit.inventory.ItemStack questItem(Player player, Quest quest) {
        final int progress = progressOf(player.getUniqueId(), quest);
        final boolean done = progress >= quest.target;
        final boolean claimed = isClaimed(player.getUniqueId(), quest);
        final List<String> lore = new ArrayList<>();
        lore.add("&7" + describe(quest));
        lore.add("");
        lore.add("&7Progress: &f" + progress + "&7/&f" + quest.target);
        lore.add(Items.bar(progress, quest.target));
        lore.add("");
        lore.add("&7Rewards:");
        lore.addAll(Rewards.describeAll(quest.rewards));
        lore.add("");
        lore.add(claimed ? "&a&lCLAIMED" : done ? "&e&lClick to claim!" : "&7In progress...");
        final var item = Items.of(claimed ? Material.LIME_DYE : quest.icon, quest.name, lore);
        return done && !claimed ? Items.glow(item) : item;
    }

    public void openMenu(Player player) {
        final Menu menu = new Menu("&8Quests", 5);
        int row = 1;
        for (Period period : Period.values()) {
            final List<Quest> list = active(period);
            menu.set(row == 1 ? 4 : 22, Items.of(period.icon, "&6&l" + period.title() + " quests",
                    "&7New quests in &f" + TimeUtil.duration(secondsLeft(period)),
                    "&7Finish them to get battle pass XP."));
            for (int i = 0; i < list.size(); i++) {
                final Quest quest = list.get(i);
                menu.set(Items.grid(i, list.size(), row), questItem(player, quest), c -> {
                    final String error = claim(c.player(), quest);
                    if (error != null) c.player().sendMessage(CC.t("&c" + error));
                    openMenu(c.player());
                });
            }
            if (list.isEmpty()) menu.set(Items.grid(0, 1, row), Items.of(Material.BARRIER, "&7No quests right now"));
            row = 3;
        }
        final int claimable = claimableCount(player);
        menu.set(40, Items.of(Material.EMERALD, "&a&lClaim all", claimable > 0
                        ? "&7You can claim &f" + claimable + " &7rewards." : "&7Nothing to claim right now."), c -> {
            if (claimAll(c.player()) == 0) c.player().sendMessage(CC.t("&cNothing to claim right now."));
            openMenu(c.player());
        });
        menu.set(36, Items.of(Material.NETHER_STAR, "&eRewards hub", "&7Login streak, advent, achievements..."),
                c -> c.player().performCommand("rewards"));
        if (player.hasPermission(ADMIN_PERMISSION))
            menu.set(44, Items.of(Material.COMMAND_BLOCK, "&c&lAdmin panel"), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }

    // ------------------------------------------------------------------ admin panel

    public void openAdmin(Player player, int page) {
        final List<Quest> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Quests admin &7(" + (current + 1) + "/" + pages + ")", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final Quest quest = list.get(index);
            menu.set(i, Items.of(quest.icon, quest.name, "&7id: &f" + quest.id,
                    "&7" + quest.period.title() + " &8- &7" + describe(quest),
                    "&7Rewards: &f" + quest.rewards.size(), quest.enabled ? "&aEnabled" : "&cDisabled", "", "&eClick to edit"),
                    c -> openEdit(c.player(), quest));
        }
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openAdmin(c.player(), current - 1));
        menu.set(46, Items.back(), c -> openMenu(c.player()));
        menu.set(47, Items.of(Material.COMPARATOR, "&eSettings", "&7How many quests are picked,", "&7and the time zone."), c -> openSettings(c.player()));
        menu.set(48, Items.of(Material.CLOCK, "&ePick new DAILY quests now", "&7Everybody gets the new picks."), c -> {
            reroll(Period.DAILY);
            c.player().sendMessage(CC.t(PREFIX + "New daily quests picked."));
        });
        menu.set(49, Items.of(Material.EMERALD, "&a&lNew quest"), c ->
                Ui.prompt(c.player(), "Id of the new quest (letters, numbers, _ -):", text -> {
                    final Quest created = create(text);
                    if (created == null) {
                        c.player().sendMessage(CC.t("&cInvalid id or it exists already."));
                        openAdmin(c.player(), current);
                        return;
                    }
                    openEdit(c.player(), created);
                }, () -> openAdmin(c.player(), current)));
        menu.set(50, Items.of(Material.CLOCK, "&ePick new WEEKLY quests now", "&7Everybody gets the new picks."), c -> {
            reroll(Period.WEEKLY);
            c.player().sendMessage(CC.t(PREFIX + "New weekly quests picked."));
        });
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openAdmin(c.player(), current + 1));
        menu.fillEmpty().open(player);
    }

    private void openEdit(Player player, Quest quest) {
        final Menu menu = new Menu("&8Edit: " + quest.id, 4);
        final Runnable again = () -> openEdit(player, quest);
        menu.set(4, Items.of(quest.icon, quest.name, "&7" + describe(quest), "&7" + quest.period.title()));
        menu.set(10, Items.of(Material.NAME_TAG, "&eName", "&7" + quest.name, "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New name (colour codes with &):", text -> {
                    quest.name = text;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(11, Items.of(Material.ITEM_FRAME, "&eIcon", "&7" + quest.icon.name(), "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Material name of the icon (e.g. DIAMOND_SWORD):", text -> {
                    final Material material = Items.material(text, null);
                    if (material == null) c.player().sendMessage(CC.t("&cThat is not an item."));
                    else {
                        quest.icon = material;
                        saveDefs();
                    }
                    again.run();
                }, again));
        menu.set(12, Items.of(Material.CLOCK, "&ePeriod: &f" + quest.period.title(), "", "&eClick to switch daily/weekly"), c -> {
            quest.period = quest.period == Period.DAILY ? Period.WEEKLY : Period.DAILY;
            saveDefs();
            again.run();
        });
        menu.set(13, Items.of(quest.objective.icon, "&eObjective: &f" + quest.objective.title(), "", "&eClick for the next objective"), c -> {
            quest.objective = Objective.values()[(quest.objective.ordinal() + 1) % Objective.values().length];
            if (quest.objective == Objective.STREAK_KILLS && quest.param < 1) quest.param = 5;
            saveDefs();
            again.run();
        });
        menu.set(14, Items.of(Material.COMPARATOR, "&eTarget: &f" + quest.target, "&7How much is needed.", "", "&eClick to change"), c ->
                Ui.promptInt(c.player(), "New target:", 1, 1_000_000, n -> {
                    quest.target = n;
                    saveDefs();
                    again.run();
                }, again));
        if (quest.objective == Objective.STREAK_KILLS) {
            menu.set(15, Items.of(Material.GOLDEN_SWORD, "&eMinimum victim killstreak: &f" + quest.param, "", "&eClick to change"), c ->
                    Ui.promptInt(c.player(), "Minimum killstreak of the victim:", 1, 1000, n -> {
                        quest.param = n;
                        saveDefs();
                        again.run();
                    }, again));
        }
        menu.set(16, Items.of(Material.CHEST, "&6Rewards", Rewards.describeAll(quest.rewards)), c ->
                RewardEditor.open(c.player(), "&8Rewards: " + quest.id, quest.rewards, this::saveDefs, again));
        menu.set(27, Items.back(), c -> openAdmin(c.player(), 0));
        menu.set(29, Items.of(quest.enabled ? Material.LIME_DYE : Material.RED_DYE, "&eEnabled: " + (quest.enabled ? "&aYES" : "&cNO"),
                "&7Disabled quests are never picked.", "", "&eClick to toggle"), c -> {
            quest.enabled = !quest.enabled;
            saveDefs();
            again.run();
        });
        menu.set(31, Items.of(Material.TNT, "&c&lDelete"), c ->
                Ui.confirm(c.player(), "&8Delete " + quest.id + "?", "Delete " + quest.id, () -> {
                    delete(quest.id);
                    openAdmin(c.player(), 0);
                }, again));
        menu.fillEmpty().open(player);
    }

    private void openSettings(Player player) {
        final Menu menu = new Menu("&8Quest settings", 3);
        menu.set(10, Items.of(Material.PAPER, "&eDaily quests per day: &f" + (dailyCount <= 0 ? "all" : dailyCount),
                "&7Left +1, right -1. 0 = all of them.", "&7Shown: at most " + MAX_ACTIVE), c -> {
            dailyCount = Math.max(0, Math.min(MAX_ACTIVE, dailyCount + (c.left() ? 1 : -1)));
            saveDefs();
            openSettings(c.player());
        });
        menu.set(12, Items.of(Material.PAPER, "&eWeekly quests per week: &f" + (weeklyCount <= 0 ? "all" : weeklyCount),
                "&7Left +1, right -1. 0 = all of them.", "&7Shown: at most " + MAX_ACTIVE), c -> {
            weeklyCount = Math.max(0, Math.min(MAX_ACTIVE, weeklyCount + (c.left() ? 1 : -1)));
            saveDefs();
            openSettings(c.player());
        });
        menu.set(14, Items.of(Material.COMPASS, "&eTime zone: &f" + (timezone.isBlank() ? zone.getId() + " (server)" : timezone),
                "&7Daily quests change at midnight", "&7in this zone, weekly on Monday.", "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Time zone, e.g. Europe/Moscow or Europe/Stockholm ('server' = server time):", text -> {
                    if (text.equalsIgnoreCase("server")) {
                        timezone = "";
                    } else {
                        try {
                            ZoneId.of(text.trim());
                            timezone = text.trim();
                        } catch (Exception ex) {
                            c.player().sendMessage(CC.t("&cUnknown time zone."));
                            openSettings(c.player());
                            return;
                        }
                    }
                    zone = TimeUtil.zone(timezone);
                    saveDefs();
                    ensureCurrent(false);
                    openSettings(c.player());
                }, () -> openSettings(c.player())));
        menu.set(16, Items.of(Material.BOOK, "&eTip", "&7Changes of the counts apply", "&7at the next reset, or use", "&7\"Pick new quests now\"."));
        menu.set(18, Items.back(), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }
}
