package me.pafias.pffa.achievements;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.rewards.Reward;
import me.pafias.pffa.rewards.RewardEditor;
import me.pafias.pffa.rewards.Rewards;
import me.pafias.pffa.ui.Items;
import me.pafias.pffa.ui.Menu;
import me.pafias.pffa.ui.Ui;
import me.pafias.pffa.util.YamlStore;
import me.pafias.putils.CC;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Achievements: /achievements. Every achievement has a type (kills, killstreak, duel wins, ...), a target and
 * rewards. Rewards are given the moment the achievement is unlocked, so a TAG reward is a tag the player can
 * wear with /tags. Everything is edited in game with /achievements admin. File: achievements.yml
 */
public class AchievementManager {

    public static final String ADMIN_PERMISSION = "ffa.achievements.admin";
    private static final String PREFIX = "&6[Achievements] &f";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.systemDefault());

    public enum Type {
        KILLS("Total kills", Material.IRON_SWORD, null),
        DEATHS("Total deaths", Material.SKELETON_SKULL, null),
        KILLSTREAK("Best killstreak", Material.BLAZE_POWDER, null),
        XP("Total XP", Material.EXPERIENCE_BOTTLE, null),
        DUEL_WINS("Duels won", Material.DIAMOND_SWORD, "duel_wins"),
        QUESTS_COMPLETED("Quests completed", Material.WRITABLE_BOOK, "quests_completed"),
        LOGIN_STREAK("Daily login streak", Material.CLOCK, "login_streak"),
        GUILD_WAR_WINS("Guild wars won", Material.SHIELD, "war_wins");

        private final String title;
        private final Material icon;
        private final String counter;

        Type(String title, Material icon, String counter) {
            this.title = title;
            this.icon = icon;
            this.counter = counter;
        }

        public String title() {
            return title;
        }
    }

    public static final class Achievement {
        public final String id;
        public String name;
        public String description;
        public Material icon;
        public Type type;
        public int target;
        public boolean hidden;
        public final List<Reward> rewards = new ArrayList<>();

        Achievement(String id, String name, String description, Material icon, Type type, int target) {
            this.id = id;
            this.name = name;
            this.description = description;
            this.icon = icon;
            this.type = type;
            this.target = target;
        }
    }

    private final pFFA plugin;
    private final YamlStore store;
    private final Map<String, Achievement> achievements = new LinkedHashMap<>();
    private boolean broadcast = true;

    public AchievementManager(pFFA plugin) {
        this.plugin = plugin;
        this.store = new YamlStore(plugin, "achievements.yml", 30);
        load();
    }

    public void shutdown() {
        store.shutdown();
    }

    // ------------------------------------------------------------------ storage

    private void load() {
        achievements.clear();
        final ConfigurationSection cfg = store.cfg();
        if (store.isFresh()) {
            defaults();
            saveDefs();
            return;
        }
        broadcast = cfg.getBoolean("settings.broadcast", true);
        final ConfigurationSection section = cfg.getConfigurationSection("achievements");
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
            final Achievement a = new Achievement(id, s.getString("name", "&f" + id), s.getString("description", ""),
                    Items.material(s.getString("icon"), type.icon), type, Math.max(1, s.getInt("target", 1)));
            a.hidden = s.getBoolean("hidden", false);
            a.rewards.addAll(Rewards.load(s, "rewards"));
            achievements.put(id, a);
        }
    }

    public void saveDefs() {
        final ConfigurationSection cfg = store.cfg();
        cfg.set("settings.broadcast", broadcast);
        cfg.set("achievements", null);
        for (Achievement a : achievements.values()) {
            final String path = "achievements." + a.id;
            cfg.set(path + ".name", a.name);
            cfg.set(path + ".description", a.description);
            cfg.set(path + ".icon", a.icon.name());
            cfg.set(path + ".type", a.type.name());
            cfg.set(path + ".target", a.target);
            cfg.set(path + ".hidden", a.hidden);
            Rewards.save(cfg, path + ".rewards", a.rewards);
        }
        store.markDirty();
    }

    private void def(String id, String name, String description, Material icon, Type type, int target, String tagDisplay, int xp) {
        final Achievement a = new Achievement(id, name, description, icon, type, target);
        if (tagDisplay != null) {
            final CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
            if (cosmetics != null) {
                cosmetics.createTag(id, tagDisplay); // no-op when a tag with this id exists already
                a.rewards.add(new Reward(Reward.Type.TAG, id, 1));
            }
        }
        if (xp > 0) a.rewards.add(Reward.xp(xp));
        achievements.put(id, a);
    }

    private void defaults() {
        def("firstblood", "&cFirst Blood", "Get your first kill in FFA.", Material.IRON_SWORD, Type.KILLS, 1, "&c[First Blood]", 25);
        def("slayer", "&6Slayer", "Get 100 kills in FFA.", Material.DIAMOND_SWORD, Type.KILLS, 100, "&6[Slayer]", 150);
        def("warlord", "&4Warlord", "Get 1000 kills in FFA.", Material.NETHERITE_SWORD, Type.KILLS, 1000, "&4[Warlord]", 600);
        def("unstoppable", "&eUnstoppable", "Reach a killstreak of 10.", Material.BLAZE_POWDER, Type.KILLSTREAK, 10, "&e[Unstoppable]", 200);
        def("duelist", "&bDuelist", "Win 10 duels.", Material.SHIELD, Type.DUEL_WINS, 10, "&b[Duelist]", 200);
        def("hunter", "&aQuest hunter", "Complete 25 quests.", Material.WRITABLE_BOOK, Type.QUESTS_COMPLETED, 25, "&a[Hunter]", 250);
        def("loyal", "&dLoyal", "Log in 7 days in a row.", Material.CLOCK, Type.LOGIN_STREAK, 7, "&d[Loyal]", 150);
        def("warrior", "&cGuild warrior", "Win 3 guild wars.", Material.RED_BANNER, Type.GUILD_WAR_WINS, 3, "&c[Warrior]", 300);
    }

    // ------------------------------------------------------------------ access

    public List<Achievement> all() {
        return new ArrayList<>(achievements.values());
    }

    public Achievement get(String id) {
        return id == null ? null : achievements.get(id.toLowerCase(Locale.ROOT));
    }

    public Achievement create(String id) {
        id = id.toLowerCase(Locale.ROOT);
        if (!id.matches("[a-z0-9_\\-]{1,24}") || achievements.containsKey(id)) return null;
        final Achievement a = new Achievement(id, "&f" + Items.pretty(id), "Describe it here.", Material.NETHER_STAR, Type.KILLS, 10);
        a.rewards.add(Reward.xp(100));
        achievements.put(id, a);
        saveDefs();
        return a;
    }

    public boolean delete(String id) {
        if (achievements.remove(id.toLowerCase(Locale.ROOT)) == null) return false;
        final ConfigurationSection players = store.cfg().getConfigurationSection("players");
        if (players != null) for (String uuid : players.getKeys(false)) players.set(uuid + ".unlocked." + id, null);
        saveDefs();
        return true;
    }

    public boolean isUnlocked(UUID uuid, String id) {
        return store.cfg().contains("players." + uuid + ".unlocked." + id);
    }

    public int unlockedCount(UUID uuid) {
        int count = 0;
        for (String id : achievements.keySet()) if (isUnlocked(uuid, id)) count++;
        return count;
    }

    public int counter(UUID uuid, String key) {
        return store.cfg().getInt("players." + uuid + ".counters." + key, 0);
    }

    public int valueOf(Player player, Type type) {
        final User user = plugin.getSM().getUserManager().getUser(player);
        return switch (type) {
            case KILLS -> user == null ? 0 : user.getKills();
            case DEATHS -> user == null ? 0 : user.getDeaths();
            case KILLSTREAK -> user == null ? 0 : user.getBestKillstreak();
            case XP -> user == null ? 0 : user.getXp();
            default -> counter(player.getUniqueId(), type.counter);
        };
    }

    // ------------------------------------------------------------------ events

    private void addCounter(Player player, String key, int amount) {
        store.cfg().set("players." + player.getUniqueId() + ".counters." + key, counter(player.getUniqueId(), key) + amount);
        store.markDirty();
        check(player, true);
    }

    public void onDuelWin(Player player) {
        addCounter(player, "duel_wins", 1);
    }

    public void onQuestClaimed(Player player) {
        addCounter(player, "quests_completed", 1);
    }

    public void onWarWin(Player player) {
        addCounter(player, "war_wins", 1);
    }

    public void onLoginStreak(Player player, int streak) {
        if (streak > counter(player.getUniqueId(), "login_streak")) {
            store.cfg().set("players." + player.getUniqueId() + ".counters.login_streak", streak);
            store.markDirty();
        }
        check(player, true);
    }

    /** Unlocks everything the player has reached. {@code announce}: broadcast to the server (off for the join check). */
    public void check(Player player, boolean announce) {
        for (Achievement a : achievements.values()) {
            if (isUnlocked(player.getUniqueId(), a.id)) continue;
            if (valueOf(player, a.type) >= a.target) unlock(player, a, announce);
        }
    }

    public boolean unlock(Player player, Achievement a, boolean announce) {
        if (isUnlocked(player.getUniqueId(), a.id)) return false;
        store.cfg().set("players." + player.getUniqueId() + ".unlocked." + a.id, System.currentTimeMillis());
        store.markDirty();
        player.sendTitle(CC.t("&6&lAchievement!"), CC.t(a.name), 5, 50, 15);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        player.sendMessage(CC.t(PREFIX + "You unlocked &e" + CC.t(a.name) + "&f! &7" + a.description));
        Rewards.giveAll(player, a.rewards, PREFIX);
        if (announce && broadcast) {
            final String shown = me.pafias.pffa.disguise.DisguiseManager.nameOf(player);
            for (Player other : Bukkit.getOnlinePlayers())
                if (!other.equals(player)) other.sendMessage(CC.t(PREFIX + "&b" + shown + " &funlocked the achievement " + a.name + "&f!"));
        }
        return true;
    }

    public boolean reset(UUID uuid, String id) {
        final Achievement a = get(id);
        if (a == null) return false;
        store.cfg().set("players." + uuid + ".unlocked." + a.id, null);
        store.markDirty();
        return true;
    }

    // ------------------------------------------------------------------ player menu

    public void openMenu(Player player, int page) {
        final List<Achievement> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Achievements &7(" + (current + 1) + "/" + pages + ")", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final Achievement a = list.get(index);
            final boolean unlocked = isUnlocked(player.getUniqueId(), a.id);
            if (!unlocked && a.hidden) {
                menu.set(i, Items.of(Material.BARRIER, "&8??? &7(hidden)", "&7Keep playing to find it."));
                continue;
            }
            final List<String> lore = new ArrayList<>();
            lore.add("&7" + a.description);
            lore.add("");
            if (unlocked) {
                final long time = store.cfg().getLong("players." + player.getUniqueId() + ".unlocked." + a.id);
                lore.add("&a&lUNLOCKED &7" + DATE.format(Instant.ofEpochMilli(time)));
            } else {
                final int value = Math.min(valueOf(player, a.type), a.target);
                lore.add("&7" + a.type.title() + ": &f" + value + "&7/&f" + a.target);
                lore.add(Items.bar(value, a.target));
            }
            lore.add("");
            lore.add("&7Rewards:");
            lore.addAll(Rewards.describeAll(a.rewards));
            final var item = Items.of(unlocked ? a.icon : Material.GRAY_DYE, a.name, lore);
            menu.set(i, unlocked ? Items.glow(item) : item);
        }
        menu.set(49, Items.of(Material.NETHER_STAR, "&6Unlocked: &f" + unlockedCount(player.getUniqueId()) + "&7/&f" + list.size(),
                "&7Tag rewards can be worn with &f/tags"));
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openMenu(c.player(), current - 1));
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openMenu(c.player(), current + 1));
        if (player.hasPermission(ADMIN_PERMISSION))
            menu.set(52, Items.of(Material.COMMAND_BLOCK, "&c&lAdmin panel"), c -> openAdmin(c.player(), 0));
        menu.fillEmpty().open(player);
    }

    // ------------------------------------------------------------------ admin panel

    public void openAdmin(Player player, int page) {
        final List<Achievement> list = all();
        final int pages = Ui.pageCount(list.size(), 45);
        final int current = Math.max(0, Math.min(page, pages - 1));
        final Menu menu = new Menu("&8Achievements admin &7(" + (current + 1) + "/" + pages + ")", 6);
        for (int i = 0; i < 45; i++) {
            final int index = current * 45 + i;
            if (index >= list.size()) break;
            final Achievement a = list.get(index);
            menu.set(i, Items.of(a.icon, a.name, "&7id: &f" + a.id, "&7" + a.type.title() + ": &f" + a.target,
                    "&7Rewards: &f" + a.rewards.size() + (a.hidden ? " &8(hidden)" : ""), "", "&eClick to edit"),
                    c -> openEdit(c.player(), a));
        }
        if (current > 0) menu.set(45, Items.of(Material.ARROW, "&ePrevious page"), c -> openAdmin(c.player(), current - 1));
        menu.set(46, Items.back(), c -> openMenu(c.player(), 0));
        menu.set(48, Items.of(Material.BELL, "&eBroadcast unlocks: " + (broadcast ? "&aON" : "&cOFF"),
                "&7Tell the whole server when", "&7somebody unlocks something.", "", "&eClick to toggle"), c -> {
            broadcast = !broadcast;
            saveDefs();
            openAdmin(c.player(), current);
        });
        menu.set(49, Items.of(Material.EMERALD, "&a&lNew achievement"), c ->
                Ui.prompt(c.player(), "Id of the new achievement (letters, numbers, _ -):", text -> {
                    final Achievement created = create(text);
                    if (created == null) {
                        c.player().sendMessage(CC.t("&cInvalid id or it exists already."));
                        openAdmin(c.player(), current);
                        return;
                    }
                    openEdit(c.player(), created);
                }, () -> openAdmin(c.player(), current)));
        menu.set(50, Items.of(Material.HOPPER, "&eRe-check all online players", "&7Unlocks what players already reached."), c -> {
            for (Player online : Bukkit.getOnlinePlayers()) check(online, false);
            c.player().sendMessage(CC.t(PREFIX + "Checked all online players."));
        });
        if (current < pages - 1) menu.set(53, Items.of(Material.ARROW, "&eNext page"), c -> openAdmin(c.player(), current + 1));
        menu.fillEmpty().open(player);
    }

    private void openEdit(Player player, Achievement a) {
        final Menu menu = new Menu("&8Edit: " + a.id, 4);
        final Runnable again = () -> openEdit(player, a);
        menu.set(4, Items.of(a.icon, a.name, "&7" + a.description, "&7" + a.type.title() + ": &f" + a.target));
        menu.set(10, Items.of(Material.NAME_TAG, "&eName", "&7" + a.name, "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New name (colour codes with &):", text -> {
                    a.name = text;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(11, Items.of(Material.WRITABLE_BOOK, "&eDescription", "&7" + a.description, "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "New description:", text -> {
                    a.description = text;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(12, Items.of(Material.ITEM_FRAME, "&eIcon", "&7" + a.icon.name(), "", "&eClick to change"), c ->
                Ui.prompt(c.player(), "Material name of the icon (e.g. DIAMOND_SWORD):", text -> {
                    final Material material = Items.material(text, null);
                    if (material == null) c.player().sendMessage(CC.t("&cThat is not an item."));
                    else {
                        a.icon = material;
                        saveDefs();
                    }
                    again.run();
                }, again));
        menu.set(13, Items.of(a.type.icon, "&eType: &f" + a.type.title(), "&7What is counted.", "", "&eClick for the next type"), c -> {
            a.type = Type.values()[(a.type.ordinal() + 1) % Type.values().length];
            saveDefs();
            again.run();
        });
        menu.set(14, Items.of(Material.COMPARATOR, "&eTarget: &f" + a.target, "&7How much is needed.", "", "&eClick to change"), c ->
                Ui.promptInt(c.player(), "New target:", 1, 10_000_000, n -> {
                    a.target = n;
                    saveDefs();
                    again.run();
                }, again));
        menu.set(15, Items.of(a.hidden ? Material.ENDER_EYE : Material.ENDER_PEARL, "&eHidden: " + (a.hidden ? "&aYES" : "&cNO"),
                "&7Hidden achievements show", "&7as ??? until they are unlocked.", "", "&eClick to toggle"), c -> {
            a.hidden = !a.hidden;
            saveDefs();
            again.run();
        });
        menu.set(16, Items.of(Material.CHEST, "&6Rewards", Rewards.describeAll(a.rewards)), c ->
                RewardEditor.open(c.player(), "&8Rewards: " + a.id, a.rewards, this::saveDefs, again));
        menu.set(27, Items.back(), c -> openAdmin(c.player(), 0));
        menu.set(31, Items.of(Material.TNT, "&c&lDelete", "&7Players keep their rewards."), c ->
                Ui.confirm(c.player(), "&8Delete " + a.id + "?", "Delete " + a.id, () -> {
                    delete(a.id);
                    openAdmin(c.player(), 0);
                }, again));
        menu.fillEmpty().open(player);
    }
}
