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
import me.pafias.putils.Tasks;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Daily login rewards with a streak: /daily. One reward per calendar day; the streak grows when you claim on
 * consecutive days, the last day of the cycle (day 7 by default) is the big one. After the last day the cycle
 * starts again. Edited in game with /daily admin. File: daily.yml
 */
public class DailyManager {

    public static final String ADMIN_PERMISSION = "ffa.daily.admin";
    private static final String PREFIX = "&6[Daily] &f";
    public static final int MAX_CYCLE = 28;

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<Integer, List<Reward>> rewards = new HashMap<>();
    private int cycle = 7;
    private boolean resetOnMiss = true;
    private String timezone = "";
    private ZoneId zone = ZoneId.systemDefault();

    public DailyManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "daily.yml", 30);
        load();
    }

    public void shutdown() {
        store.shutdown();
    }

    public ZoneId zone() {
        return zone;
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        rewards.clear();
        final ConfigurationSection cfg = store.cfg();
        if (store.isFresh()) {
            defaults();
            saveDefs();
            return;
        }
        cycle = Math.max(1, Math.min(MAX_CYCLE, cfg.getInt("settings.cycle_days", 7)));
        resetOnMiss = cfg.getBoolean("settings.reset_on_miss", true);
        timezone = cfg.getString("settings.timezone", "");
        zone = TimeUtil.zone(timezone);
        for (int day = 1; day <= MAX_CYCLE; day++) rewards.put(day, new ArrayList<>(Rewards.load(cfg, "rewards.day" + day)));
    }

    public void saveDefs() {
        final ConfigurationSection cfg = store.cfg();
        cfg.set("settings.cycle_days", cycle);
        cfg.set("settings.reset_on_miss", resetOnMiss);
        cfg.set("settings.timezone", timezone);
        for (int day = 1; day <= MAX_CYCLE; day++) Rewards.save(cfg, "rewards.day" + day, rewardsOf(day));
        store.markDirty();
    }

    private void defaults() {
        final int[] xp = {25, 40, 60, 80, 100, 150, 300};
        for (int day = 1; day <= MAX_CYCLE; day++) rewards.put(day, new ArrayList<>());
        for (int day = 1; day <= xp.length; day++) rewards.get(day).add(Reward.xp(xp[day - 1]));
        rewards.get(7).add(new Reward(Reward.Type.KILLSOUND, "trident", 1));
    }

    public List<Reward> rewardsOf(int day) {
        return rewards.computeIfAbsent(day, ignored -> new ArrayList<>());
    }

    // ------------------------------------------------------------------ streak

    private LocalDate today() {
        return TimeUtil.today(zone);
    }

    private LocalDate lastClaim(UUID uuid) {
        final String text = store.cfg().getString("players." + uuid + ".last");
        try {
            return text == null ? null : LocalDate.parse(text);
        } catch (Exception ex) {
            return null;
        }
    }

    public boolean claimedToday(UUID uuid) {
        return today().equals(lastClaim(uuid));
    }

    /** The streak as it is right now (a missed day resets it when reset_on_miss is on). */
    public int currentStreak(UUID uuid) {
        final LocalDate last = lastClaim(uuid);
        if (last == null) return 0;
        final int stored = store.cfg().getInt("players." + uuid + ".streak", 0);
        if (last.equals(today()) || last.equals(today().minusDays(1))) return stored;
        return resetOnMiss ? 0 : stored;
    }

    /** How many days of the current cycle are done. */
    public int doneDays(UUID uuid) {
        final int streak = currentStreak(uuid);
        if (streak == 0) return 0;
        return claimedToday(uuid) ? ((streak - 1) % cycle) + 1 : streak % cycle;
    }

    /** @return null on success, otherwise the error */
    public String claim(Player player) {
        final UUID uuid = player.getUniqueId();
        if (claimedToday(uuid)) return "You already claimed today's reward. Come back tomorrow!";
        final int streak = currentStreak(uuid) + 1;
        final int day = ((streak - 1) % cycle) + 1;
        store.cfg().set("players." + uuid + ".last", today().toString());
        store.cfg().set("players." + uuid + ".streak", streak);
        store.markDirty();
        player.sendMessage(CC.t(PREFIX + "Day &e" + day + "&f of your login streak (&e" + streak + " &fin a row)!"));
        Rewards.giveAll(player, rewardsOf(day), PREFIX);
        player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, day == cycle ? 0.8f : 1.3f);
        final var achievements = plugin.getSM().getAchievementManager();
        if (achievements != null) achievements.onLoginStreak(player, streak);
        return null;
    }

    /** Tells a player who joined that his reward is ready. */
    public void notifyOnJoin(Player player) {
        Tasks.runLaterSync(80L, () -> {
            if (!player.isOnline() || claimedToday(player.getUniqueId())) return;
            player.sendMessage(CC.a(PREFIX + "Your daily reward is ready! &e&l[CLICK TO CLAIM]")
                    .clickEvent(ClickEvent.runCommand("/daily"))
                    .hoverEvent(HoverEvent.showText(CC.a("&7Open /daily"))));
        });
    }

    // ------------------------------------------------------------------ player menu

    private static int rows(int cycle) {
        return Math.min(6, (cycle + 6) / 7 + 2);
    }

    public void openMenu(Player player) {
        final UUID uuid = player.getUniqueId();
        final Menu menu = new Menu("&8Daily rewards", rows(cycle));
        final int streak = currentStreak(uuid);
        final boolean claimedToday = claimedToday(uuid);
        final int done = doneDays(uuid);
        menu.set(4, Items.of(Material.CLOCK, "&6&lLogin streak: &f" + streak + (streak == 1 ? " day" : " days"),
                claimedToday ? "&aToday's reward is claimed." : "&eToday's reward is waiting for you!",
                claimedToday ? "&7Next reward in &f" + TimeUtil.duration(TimeUtil.secondsUntilTomorrow(zone)) : "",
                "", "&7Log in every day. Missing a day", resetOnMiss ? "&7resets the streak." : "&7does not matter."));
        for (int i = 0; i < cycle; i++) {
            final int day = i + 1;
            final boolean claimed = day <= done;
            final boolean claimable = !claimedToday && day == done + 1;
            final List<String> lore = new ArrayList<>(Rewards.describeAll(rewardsOf(day)));
            lore.add(0, "&7Rewards:");
            lore.add("");
            lore.add(claimed ? "&a&lCLAIMED" : claimable ? "&e&lClick to claim!" : "&7Not available yet");
            final Material material = claimed ? Material.LIME_STAINED_GLASS_PANE : day == cycle ? Material.ENDER_CHEST : Material.CHEST;
            final var item = Items.amount(Items.of(material, (day == cycle ? "&d&lDay " : "&eDay ") + day, lore), day);
            menu.set(Items.grid(i, 7, 1), claimable ? Items.glow(item) : item, c -> {
                if (!claimable) return;
                final String error = claim(c.player());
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
        final Menu menu = new Menu("&8Daily rewards admin", rows(cycle));
        menu.set(2, Items.of(Material.COMPARATOR, "&eCycle length: &f" + cycle + " days",
                "&7The last day is the big reward.", "", "&eLeft-click: &7+1", "&eRight-click: &7-1"), c -> {
            cycle = Math.max(1, Math.min(MAX_CYCLE, cycle + (c.left() ? 1 : -1)));
            saveDefs();
            openAdmin(c.player());
        });
        menu.set(4, Items.of(resetOnMiss ? Material.RED_DYE : Material.LIME_DYE, "&eMissing a day resets the streak: " + (resetOnMiss ? "&aYES" : "&cNO"),
                "", "&eClick to toggle"), c -> {
            resetOnMiss = !resetOnMiss;
            saveDefs();
            openAdmin(c.player());
        });
        menu.set(6, Items.of(Material.COMPASS, "&eTime zone: &f" + (timezone.isBlank() ? zone.getId() + " (server)" : timezone),
                "&7A new day starts at midnight in", "&7this zone (also used by the advent", "&7calendar).", "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Time zone, e.g. Europe/Moscow or Europe/Stockholm ('server' = server time):", text -> {
                    if (text.equalsIgnoreCase("server")) {
                        timezone = "";
                    } else {
                        try {
                            ZoneId.of(text.trim());
                            timezone = text.trim();
                        } catch (Exception ex) {
                            c.player().sendMessage(CC.t("&cUnknown time zone."));
                            openAdmin(c.player());
                            return;
                        }
                    }
                    zone = TimeUtil.zone(timezone);
                    saveDefs();
                    openAdmin(c.player());
                }, () -> openAdmin(c.player())));
        for (int i = 0; i < cycle; i++) {
            final int day = i + 1;
            final List<String> lore = new ArrayList<>(Rewards.describeAll(rewardsOf(day)));
            lore.add("");
            lore.add("&eClick to edit the rewards");
            menu.set(Items.grid(i, 7, 1), Items.amount(Items.of(day == cycle ? Material.ENDER_CHEST : Material.CHEST,
                    "&eDay " + day, lore), day), c ->
                    RewardEditor.open(c.player(), "&8Day " + day + " rewards", rewardsOf(day), this::saveDefs, () -> openAdmin(c.player())));
        }
        final int last = menu.size() - 9;
        menu.set(last, Items.back(), c -> openMenu(c.player()));
        menu.fillEmpty().open(player);
    }
}
