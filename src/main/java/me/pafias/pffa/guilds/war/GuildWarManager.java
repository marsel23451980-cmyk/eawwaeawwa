package me.pafias.pffa.guilds.war;

import me.pafias.pffa.guilds.Guild;
import me.pafias.pffa.guilds.GuildManager;
import me.pafias.pffa.guilds.GuildRole;
import me.pafias.pffa.objects.User;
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
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Guild wars: a leader or officer challenges another guild (/gw challenge), the other guild accepts, and for a
 * few minutes every kill between the two guilds scores points. The winner's online members get XP (battle pass XP)
 * and the war rewards. Wins/points are kept for a guild leaderboard (/gw top).
 * Edited in game with /gw admin. File: guildwars.yml
 */
public class GuildWarManager {

    public static final String ADMIN_PERMISSION = "ffa.guildwar.admin";
    private static final String PREFIX = "&c[GuildWar] &f";

    public static final class War {
        public final String a;
        public final String b;
        public final long endsAt;
        public int pointsA;
        public int pointsB;
        public final Map<UUID, Integer> kills = new HashMap<>();
        public final Map<UUID, Integer> deaths = new HashMap<>();
        boolean forfeit;

        War(String a, String b, long endsAt) {
            this.a = a;
            this.b = b;
            this.endsAt = endsAt;
        }

        public boolean involves(String id) {
            return a.equals(id) || b.equals(id);
        }

        public String other(String id) {
            return a.equals(id) ? b : a;
        }

        public int points(String id) {
            return a.equals(id) ? pointsA : pointsB;
        }
    }

    private record Challenge(String from, int minutes, long expires) {
    }

    private enum Sort {
        WINS("War wins"), POINTS("War points"), KILLS("Kills"), KDR("K/D ratio");

        final String title;

        Sort(String title) {
            this.title = title;
        }
    }

    private final pFFA plugin;
    private final YamlStore store;
    private final List<War> wars = new CopyOnWriteArrayList<>();
    private final Map<String, Challenge> challenges = new HashMap<>(); // target guild id -> challenge
    private final Map<String, Long> cooldowns = new HashMap<>();       // guild id -> millis
    private BukkitTask task;

    private boolean enabled = true;
    private int defaultMinutes = 10, minMinutes = 3, maxMinutes = 60;
    private int expireSeconds = 60, cooldownMinutes = 30, minOnline = 1;
    private int pointsPerKill = 1, winXp = 100, drawXp = 30, loseXp = 20;
    private final List<Reward> winRewards = new ArrayList<>();

    public GuildWarManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "guildwars.yml", 30);
        load();
        task = Tasks.runRepeatingSync(20L, 20L, this::tick);
    }

    public void shutdown() {
        if (task != null) task.cancel();
        for (War war : new ArrayList<>(wars)) end(war, null);
        store.shutdown();
    }

    private GuildManager guilds() {
        return plugin.getSM().getGuildManager();
    }

    // ------------------------------------------------------------------ settings

    private void load() {
        final ConfigurationSection c = store.cfg();
        enabled = c.getBoolean("settings.enabled", true);
        defaultMinutes = c.getInt("settings.default_minutes", 10);
        minMinutes = c.getInt("settings.min_minutes", 3);
        maxMinutes = c.getInt("settings.max_minutes", 60);
        expireSeconds = c.getInt("settings.challenge_expire_seconds", 60);
        cooldownMinutes = c.getInt("settings.cooldown_minutes", 30);
        minOnline = c.getInt("settings.min_online_members", 1);
        pointsPerKill = c.getInt("settings.points_per_kill", 1);
        winXp = c.getInt("settings.win_xp", 100);
        drawXp = c.getInt("settings.draw_xp", 30);
        loseXp = c.getInt("settings.lose_xp", 20);
        winRewards.clear();
        winRewards.addAll(Rewards.load(c, "settings.win_rewards"));
        if (store.isFresh()) saveSettings();
    }

    public void saveSettings() {
        final ConfigurationSection c = store.cfg();
        c.set("settings.enabled", enabled);
        c.set("settings.default_minutes", defaultMinutes);
        c.set("settings.min_minutes", minMinutes);
        c.set("settings.max_minutes", maxMinutes);
        c.set("settings.challenge_expire_seconds", expireSeconds);
        c.set("settings.cooldown_minutes", cooldownMinutes);
        c.set("settings.min_online_members", minOnline);
        c.set("settings.points_per_kill", pointsPerKill);
        c.set("settings.win_xp", winXp);
        c.set("settings.draw_xp", drawXp);
        c.set("settings.lose_xp", loseXp);
        Rewards.save(c, "settings.win_rewards", winRewards);
        store.markDirty();
    }

    // ------------------------------------------------------------------ stats

    public int stat(String guildId, String key) {
        return store.cfg().getInt("stats." + guildId + "." + key, 0);
    }

    private void addStat(String guildId, String key, int amount) {
        store.cfg().set("stats." + guildId + "." + key, stat(guildId, key) + amount);
        store.markDirty();
    }

    /** Guilds sorted for the leaderboard. */
    public List<Guild> top(String sortName) {
        final Sort sort = parseSort(sortName);
        final List<Guild> list = new ArrayList<>(guilds() == null ? List.of() : guilds().getGuilds());
        list.sort(Comparator.comparingDouble((Guild g) -> switch (sort) {
            case WINS -> stat(g.getId(), "wins");
            case POINTS -> stat(g.getId(), "points");
            case KILLS -> g.getKills();
            case KDR -> g.getKdr();
        }).reversed());
        return list;
    }

    private static Sort parseSort(String name) {
        try {
            return Sort.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (Exception ex) {
            return Sort.WINS;
        }
    }

    // ------------------------------------------------------------------ wars

    public War warOf(String guildId) {
        for (War war : wars) if (war.involves(guildId)) return war;
        return null;
    }

    public List<War> activeWars() {
        return new ArrayList<>(wars);
    }

    private static String name(Guild g) {
        return "&" + g.getColor() + g.getName() + "&f";
    }

    private static boolean isOfficer(Guild g, UUID uuid) {
        final GuildRole role = g.getRole(uuid);
        return role != null && role.atLeast(GuildRole.OFFICER);
    }

    private int onlineMembers(Guild g) {
        int count = 0;
        for (UUID uuid : g.getMembers().keySet()) if (Bukkit.getPlayer(uuid) != null) count++;
        return count;
    }

    /** @return null on success, otherwise the error */
    public String challenge(Player player, String targetName, int minutes) {
        final GuildManager gm = guilds();
        if (!enabled || gm == null) return "Guild wars are disabled.";
        final Guild mine = gm.getGuildOf(player);
        if (mine == null) return "You are not in a guild.";
        if (!isOfficer(mine, player.getUniqueId())) return "Only the leader and officers can start wars.";
        final Guild target = gm.getGuild(targetName);
        if (target == null) return "There is no guild with that name or tag.";
        if (target == mine) return "You cannot fight your own guild.";
        if (minutes < minMinutes || minutes > maxMinutes) return "A war lasts between " + minMinutes + " and " + maxMinutes + " minutes.";
        if (warOf(mine.getId()) != null) return "Your guild is in a war already.";
        if (warOf(target.getId()) != null) return "That guild is in a war already.";
        final long now = System.currentTimeMillis();
        for (Guild g : List.of(mine, target)) {
            final Long until = cooldowns.get(g.getId());
            if (until != null && until > now)
                return g.getName() + " must rest for " + TimeUtil.duration((until - now) / 1000) + " after its last war.";
        }
        if (onlineMembers(mine) < minOnline) return "At least " + minOnline + " of your members must be online.";
        if (onlineMembers(target) < minOnline) return "That guild does not have enough members online.";
        challenges.put(target.getId(), new Challenge(mine.getId(), minutes, now + expireSeconds * 1000L));
        gm.broadcast(mine, PREFIX + "Your guild challenged " + name(target) + " to a " + minutes + " minute war!");
        for (Map.Entry<UUID, GuildRole> entry : target.getMembers().entrySet()) {
            final Player member = Bukkit.getPlayer(entry.getKey());
            if (member == null || !entry.getValue().atLeast(GuildRole.OFFICER)) continue;
            member.sendMessage(CC.a(PREFIX + name(mine) + " challenges your guild to a &e" + minutes + " minute &fwar! &a&l[ACCEPT]")
                    .clickEvent(ClickEvent.runCommand("/guildwar accept"))
                    .hoverEvent(HoverEvent.showText(CC.a("&7/guildwar accept"))));
            member.playSound(member.getLocation(), Sound.EVENT_RAID_HORN, 1f, 1f);
        }
        return null;
    }

    /** @return null on success, otherwise the error */
    public String accept(Player player) {
        final GuildManager gm = guilds();
        final Guild mine = gm == null ? null : gm.getGuildOf(player);
        if (mine == null) return "You are not in a guild.";
        if (!isOfficer(mine, player.getUniqueId())) return "Only the leader and officers can accept wars.";
        final Challenge challenge = challenges.get(mine.getId());
        if (challenge == null || challenge.expires() < System.currentTimeMillis()) return "There is no challenge to accept.";
        final Guild other = gm.getGuildById(challenge.from());
        challenges.remove(mine.getId());
        if (other == null) return "That guild does not exist any more.";
        if (warOf(mine.getId()) != null || warOf(other.getId()) != null) return "A guild is in a war already.";
        final War war = new War(other.getId(), mine.getId(), System.currentTimeMillis() + challenge.minutes() * 60_000L);
        wars.add(war);
        final String text = PREFIX + name(other) + " &7vs " + name(mine) + " &f- the war has begun! Duration: &e" + challenge.minutes()
                + " min&f. Every kill between the guilds scores &e" + pointsPerKill + " &fpoint(s).";
        Bukkit.broadcast(CC.a(text));
        for (Guild g : List.of(mine, other))
            for (UUID uuid : g.getMembers().keySet()) {
                final Player member = Bukkit.getPlayer(uuid);
                if (member != null) {
                    member.sendTitle(CC.t("&c&lGUILD WAR"), CC.t("&f" + other.getName() + " &7vs &f" + mine.getName()), 5, 50, 10);
                    member.playSound(member.getLocation(), Sound.EVENT_RAID_HORN, 1f, 0.8f);
                }
            }
        return null;
    }

    public String deny(Player player) {
        final GuildManager gm = guilds();
        final Guild mine = gm == null ? null : gm.getGuildOf(player);
        if (mine == null) return "You are not in a guild.";
        if (!isOfficer(mine, player.getUniqueId())) return "Only the leader and officers can do that.";
        final Challenge challenge = challenges.remove(mine.getId());
        if (challenge == null) return "There is no challenge.";
        final Guild other = gm.getGuildById(challenge.from());
        if (other != null) gm.broadcast(other, PREFIX + name(mine) + " declined your challenge.");
        return null;
    }

    public String forfeit(Player player) {
        final GuildManager gm = guilds();
        final Guild mine = gm == null ? null : gm.getGuildOf(player);
        if (mine == null) return "You are not in a guild.";
        if (mine.getRole(player.getUniqueId()) != GuildRole.LEADER) return "Only the guild leader can give up.";
        final War war = warOf(mine.getId());
        if (war == null) return "Your guild is not in a war.";
        end(war, mine.getId());
        return null;
    }

    public boolean stop(String guildNameOrTag) {
        final GuildManager gm = guilds();
        final Guild guild = gm == null ? null : gm.getGuild(guildNameOrTag);
        final War war = guild == null ? null : warOf(guild.getId());
        if (war == null) return false;
        end(war, null);
        return true;
    }

    /** Called for every FFA kill. */
    public void onKill(Player killer, Player victim) {
        final GuildManager gm = guilds();
        if (gm == null || wars.isEmpty()) return;
        final Guild kg = gm.getGuildOf(killer);
        final Guild vg = gm.getGuildOf(victim);
        if (kg == null || vg == null || kg == vg) return;
        final War war = warOf(kg.getId());
        if (war == null || !war.involves(vg.getId())) return;
        if (war.a.equals(kg.getId())) war.pointsA += pointsPerKill;
        else war.pointsB += pointsPerKill;
        war.kills.merge(killer.getUniqueId(), 1, Integer::sum);
        war.deaths.merge(victim.getUniqueId(), 1, Integer::sum);
        final Guild ga = gm.getGuildById(war.a), gb = gm.getGuildById(war.b);
        if (ga == null || gb == null) return;
        final String score = PREFIX + name(ga) + " &e" + war.pointsA + " &7: &e" + war.pointsB + " " + name(gb);
        gm.broadcast(ga, score);
        gm.broadcast(gb, score);
    }

    private void tick() {
        final GuildManager gm = guilds();
        final long now = System.currentTimeMillis();
        challenges.values().removeIf(c -> c.expires() < now);
        for (War war : new ArrayList<>(wars)) {
            final Guild ga = gm == null ? null : gm.getGuildById(war.a);
            final Guild gb = gm == null ? null : gm.getGuildById(war.b);
            if (ga == null || gb == null) {
                wars.remove(war);
                continue; // a guild was deleted: the war is cancelled
            }
            if (now >= war.endsAt) {
                end(war, null);
                continue;
            }
            final String bar = "&c\u2694 " + name(ga) + " &e" + war.pointsA + " &7: &e" + war.pointsB + " " + name(gb)
                    + " &8| &e" + TimeUtil.clock((war.endsAt - now) / 1000);
            for (Guild g : List.of(ga, gb))
                for (UUID uuid : g.getMembers().keySet()) {
                    final Player member = Bukkit.getPlayer(uuid);
                    if (member != null) member.sendActionBar(CC.a(bar));
                }
        }
    }

    /** @param forfeiter the guild that gave up (it loses), or null for a normal end */
    private void end(War war, String forfeiter) {
        if (!wars.remove(war)) return;
        final GuildManager gm = guilds();
        final Guild ga = gm == null ? null : gm.getGuildById(war.a);
        final Guild gb = gm == null ? null : gm.getGuildById(war.b);
        if (ga == null || gb == null) return;
        String winner = null;
        if (forfeiter != null) winner = war.other(forfeiter);
        else if (war.pointsA > war.pointsB) winner = war.a;
        else if (war.pointsB > war.pointsA) winner = war.b;
        final long cooldownUntil = System.currentTimeMillis() + cooldownMinutes * 60_000L;
        cooldowns.put(war.a, cooldownUntil);
        cooldowns.put(war.b, cooldownUntil);
        addStat(war.a, "points", war.pointsA);
        addStat(war.b, "points", war.pointsB);
        final String result = name(ga) + " &e" + war.pointsA + " &7: &e" + war.pointsB + " " + name(gb);
        if (winner == null) {
            addStat(war.a, "draws", 1);
            addStat(war.b, "draws", 1);
            Bukkit.broadcast(CC.a(PREFIX + "The war ended in a draw! " + result));
        } else {
            final String loser = war.other(winner);
            addStat(winner, "wins", 1);
            addStat(loser, "losses", 1);
            final Guild gw = winner.equals(war.a) ? ga : gb;
            Bukkit.broadcast(CC.a(PREFIX + name(gw) + " won the war" + (forfeiter != null ? " (the other guild gave up)" : "") + "! " + result));
        }
        for (Guild g : List.of(ga, gb)) {
            final boolean won = winner != null && winner.equals(g.getId());
            final int xp = winner == null ? drawXp : won ? winXp : loseXp;
            for (UUID uuid : g.getMembers().keySet()) {
                final Player member = Bukkit.getPlayer(uuid);
                if (member == null) continue;
                final User user = plugin.getSM().getUserManager().getUser(member);
                if (user != null && xp > 0) user.addXp(xp);
                member.sendMessage(CC.t(PREFIX + (won ? "&aVictory!" : winner == null ? "&eDraw." : "&cDefeat.") + " &f+" + xp + " XP"));
                member.sendTitle(CC.t(won ? "&a&lVICTORY" : winner == null ? "&e&lDRAW" : "&c&lDEFEAT"), CC.t(result), 5, 60, 15);
                if (won) {
                    Rewards.giveAll(member, winRewards, PREFIX);
                    final var achievements = plugin.getSM().getAchievementManager();
                    if (achievements != null) achievements.onWarWin(member);
                }
            }
        }
        store.markDirty();
    }

    // ------------------------------------------------------------------ menus

    public void openMenu(Player player) {
        final GuildManager gm = guilds();
        final Menu menu = new Menu("&8Guild wars", 3);
        final Guild mine = gm == null ? null : gm.getGuildOf(player);
        final War war = mine == null ? null : warOf(mine.getId());
        if (war != null && gm != null) {
            final Guild other = gm.getGuildById(war.other(mine.getId()));
            menu.set(11, Items.of(Material.IRON_SWORD, "&c&lWar in progress", other == null ? "" : "&7Against: " + name(other),
                    "&7Score: &e" + war.points(mine.getId()) + " &7: &e" + (war.pointsA + war.pointsB - war.points(mine.getId())),
                    "&7Time left: &f" + TimeUtil.clock((war.endsAt - System.currentTimeMillis()) / 1000)));
        } else {
            menu.set(11, Items.of(Material.CROSSBOW, "&c&lChallenge a guild", "&7Leaders and officers can start", "&7a war against another guild.", "",
                    mine == null ? "&cYou are not in a guild." : "&eClick to choose"), c -> {
                if (mine == null) return;
                openGuildPicker(c.player(), 0);
            });
        }
        menu.set(13, Items.of(Material.GOLDEN_HELMET, "&6&lGuild leaderboard", "&7Wins, points, kills and K/D.", "", "&eClick to open"), c -> openTop(c.player()));
        if (mine != null)
            menu.set(15, Items.of(Material.BOOK, "&eYour guild", "&7Wins: &f" + stat(mine.getId(), "wins"), "&7Losses: &f" + stat(mine.getId(), "losses"),
                    "&7Draws: &f" + stat(mine.getId(), "draws"), "&7War points: &f" + stat(mine.getId(), "points")));
        if (player.hasPermission(ADMIN_PERMISSION))
            menu.set(26, Items.of(Material.COMMAND_BLOCK, "&c&lAdmin panel"), c -> openAdmin(c.player()));
        menu.fillEmpty().open(player);
    }

    private void openGuildPicker(Player player, int page) {
        final GuildManager gm = guilds();
        final Guild mine = gm == null ? null : gm.getGuildOf(player);
        final List<Guild> list = new ArrayList<>();
        if (gm != null) for (Guild g : gm.getGuilds()) if (g != mine) list.add(g);
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Challenge a guild", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final Guild g = list.get(index);
            menu.set(i, Items.of(Material.RED_BANNER, name(g), "&7Members: &f" + g.size() + " &7(online &f" + onlineMembers(g) + "&7)",
                    "&7War wins: &f" + stat(g.getId(), "wins"), "", "&eClick to challenge"), c ->
                    Ui.promptInt(c.player(), "How many minutes? (" + minMinutes + "-" + maxMinutes + ", default " + defaultMinutes + ")",
                            minMinutes, maxMinutes, minutes -> {
                                final String error = challenge(c.player(), g.getId(), minutes);
                                c.player().sendMessage(CC.t(error != null ? "&c" + error : PREFIX + "Challenge sent to " + g.getName() + "."));
                            }, () -> openMenu(c.player())));
        }
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openGuildPicker(c.player(), current - 1));
        menu.set(49, Items.back(), c -> openMenu(c.player()));
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openGuildPicker(c.player(), current + 1));
        menu.fillEmpty().open(player);
    }

    public void openTop(Player player) {
        openTop(player, Sort.WINS);
    }

    private void openTop(Player player, Sort sort) {
        final List<Guild> list = top(sort.name());
        final Menu menu = new Menu("&8Guild leaderboard: " + sort.title, 6);
        for (int i = 0; i < 45 && i < list.size(); i++) {
            final Guild g = list.get(i);
            final var item = Items.of(i == 0 ? Material.GOLDEN_HELMET : i < 3 ? Material.IRON_HELMET : Material.WHITE_BANNER,
                    "&e#" + (i + 1) + " " + name(g), "&7Members: &f" + g.size(),
                    "&7War wins: &f" + stat(g.getId(), "wins") + " &7(L " + stat(g.getId(), "losses") + ", D " + stat(g.getId(), "draws") + ")",
                    "&7War points: &f" + stat(g.getId(), "points"),
                    "&7Kills: &f" + g.getKills() + " &7Deaths: &f" + g.getDeaths(),
                    "&7K/D: &f" + String.format(Locale.ROOT, "%.2f", g.getKdr()));
            menu.set(i, i < 3 ? Items.glow(item) : item);
        }
        int slot = 45;
        for (Sort s : Sort.values()) {
            final Sort chosen = s;
            final var item = Items.of(Material.PAPER, (s == sort ? "&a" : "&7") + s.title, "&eClick to sort");
            menu.set(slot++, s == sort ? Items.glow(item) : item, c -> openTop(c.player(), chosen));
        }
        menu.set(53, Items.back(), c -> openMenu(c.player()));
        menu.fillEmpty().open(player);
    }

    public void openAdmin(Player player) {
        final Menu menu = new Menu("&8Guild war admin", 4);
        final Runnable again = () -> openAdmin(player);
        menu.set(1, Items.of(enabled ? Material.LIME_DYE : Material.RED_DYE, "&eGuild wars: " + (enabled ? "&aON" : "&cOFF"), "", "&eClick to toggle"), c -> {
            enabled = !enabled;
            saveSettings();
            again.run();
        });
        number(menu, 2, "Default minutes", defaultMinutes, "Used when nobody types a length.", v -> defaultMinutes = Math.max(1, Math.min(v, maxMinutes)));
        number(menu, 3, "Minimum minutes", minMinutes, "Shortest war.", v -> minMinutes = Math.max(1, Math.min(v, maxMinutes)));
        number(menu, 4, "Maximum minutes", maxMinutes, "Longest war.", v -> maxMinutes = Math.max(minMinutes, v));
        number(menu, 5, "Challenge expires (s)", expireSeconds, "How long the other guild can accept.", v -> expireSeconds = Math.max(10, v));
        number(menu, 6, "Cooldown (minutes)", cooldownMinutes, "Rest after a war.", v -> cooldownMinutes = Math.max(0, v));
        number(menu, 7, "Min online members", minOnline, "Needed in both guilds.", v -> minOnline = Math.max(1, v));
        number(menu, 11, "Points per kill", pointsPerKill, "Score for a kill between the guilds.", v -> pointsPerKill = Math.max(1, v));
        number(menu, 12, "Win XP", winXp, "XP for each online member of the winner.", v -> winXp = Math.max(0, v));
        number(menu, 13, "Draw XP", drawXp, "XP for each online member on a draw.", v -> drawXp = Math.max(0, v));
        number(menu, 14, "Defeat XP", loseXp, "Consolation XP for the loser.", v -> loseXp = Math.max(0, v));
        menu.set(15, Items.of(Material.CHEST, "&6Extra rewards for the winner", Rewards.describeAll(winRewards)), c ->
                RewardEditor.open(c.player(), "&8War rewards", winRewards, this::saveSettings, again));
        menu.set(22, Items.of(Material.BARRIER, "&c&lStop all wars now", "&7Active wars: &f" + wars.size()), c -> {
            for (War war : new ArrayList<>(wars)) end(war, null);
            again.run();
        });
        menu.set(27, Items.back(), c -> openMenu(c.player()));
        menu.fillEmpty().open(player);
    }

    private void number(Menu menu, int slot, String title, int value, String help, java.util.function.IntConsumer setter) {
        menu.set(slot, Items.of(Material.COMPARATOR, "&e" + title + ": &f" + value, "&7" + help, "", "&eClick to change"), c ->
                Ui.promptInt(c.player(), title + " (whole number):", 0, 100_000, v -> {
                    setter.accept(v);
                    saveSettings();
                    openAdmin(c.player());
                }, () -> openAdmin(c.player())));
    }
}
