package me.pafias.pffa.duel;

import me.pafias.pffa.animations.DeathBody;
import me.pafias.pffa.objects.Kit;
import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.ScoreboardManager;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles /ft3, /ft5, /ft10, /ft15, /ft20 and /ft50 duels: "first to N" round wins
 * (N is chosen by the command that sent the challenge).
 * <p>
 * While a duel is running both players are isolated from everybody else
 * (no chat, no foreign damage, no foreign sounds when packetevents is present)
 * and see only each other. Everybody else can still WATCH the duelists
 * (config: ft10.visible_to_others), they just cannot interfere. Every round both players are teleported back to their start
 * positions, healed and given the duel kit.
 */
public class DuelManager implements Listener {

    private static final String SCOREBOARD_TITLE = "FFA PvP";
    private static final String SCOREBOARD_FOOTER = "eu.ffa.gg";
    private static final String OBJECTIVE = "duel";

    private enum State {FIGHT, BETWEEN}

    private static final class Duel {
        final Player[] players = new Player[2];
        final Location[] starts = new Location[2];
        final Location[] deathSpots = new Location[2];
        final GameMode[] previousModes = new GameMode[2];
        final int[] score = new int[2];
        final Kit kit;
        final int winTarget;
        final boolean kbSync;
        final Map<UUID, Scoreboard> boards = new HashMap<>();
        final Map<UUID, Scoreboard> previousBoards = new HashMap<>();
        final List<BukkitTask> tasks = new ArrayList<>();
        int round = 0;
        int lastWinner = -1; // index of the player who won the last round (-1 = none yet)
        State state = State.BETWEEN;
        boolean ended = false;

        Duel(Player a, Player b, Kit kit, int winTarget, boolean kbSync) {
            players[0] = a;
            players[1] = b;
            this.kit = kit;
            this.winTarget = winTarget;
            this.kbSync = kbSync;
        }

        int index(Player p) {
            return players[0].getUniqueId().equals(p.getUniqueId()) ? 0 : 1;
        }

        Player opponent(Player p) {
            return players[1 - index(p)];
        }
    }

    private record Request(UUID from, UUID to, Kit kit, int winTarget, boolean kbSync, long expiresAt) {
    }

    private final pFFA plugin;
    private final int requestTimeoutSeconds;
    private final double maxDistance;
    private final boolean isolateChat;
    private final boolean visibleToOthers;
    private final double startDistance;
    private final int deathDelayTicks;
    private final int bodyTicks;
    private final Set<String> allowedCommands = new HashSet<>();

    private final Map<UUID, Duel> duels = new ConcurrentHashMap<>();
    private final Map<UUID, Request> requests = new HashMap<>(); // key = challenged player
    /** Players for whom WE turned KnockbackSync off for the current duel (so we turn it back on afterwards). */
    private final Set<UUID> kbSyncDisabled = ConcurrentHashMap.newKeySet();

    public DuelManager(pFFA plugin) {
        this.plugin = plugin;
        requestTimeoutSeconds = Math.max(5, plugin.getConfig().getInt("ft10.request_timeout_seconds", 30));
        maxDistance = Math.max(1, plugin.getConfig().getDouble("ft10.max_distance", 10.0));
        isolateChat = plugin.getConfig().getBoolean("ft10.isolate_chat", true);
        visibleToOthers = plugin.getConfig().getBoolean("ft10.visible_to_others", true);
        startDistance = Math.max(1, plugin.getConfig().getDouble("ft10.start_distance", 8.0));
        deathDelayTicks = Math.max(10, plugin.getConfig().getInt("ft10.death_delay_ticks", 40));
        bodyTicks = deathDelayTicks;
        final List<String> cmds = plugin.getConfig().isList("ft10.allowed_commands")
                ? plugin.getConfig().getStringList("ft10.allowed_commands")
                : List.of("stats", "leaderboard", "lb", "compare", "msg", "tell", "w", "r", "reply");
        for (String c : cmds)
            allowedCommands.add(c.toLowerCase(Locale.ROOT).replace("/", ""));
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    // ------------------------------------------------------------------ API

    public boolean isInDuel(Player player) {
        return player != null && duels.containsKey(player.getUniqueId());
    }

    @Nullable
    public Player getOpponent(Player player) {
        final Duel duel = duels.get(player.getUniqueId());
        return duel == null ? null : duel.opponent(player);
    }

    /**
     * @return the number of round wins needed in the duel the player is in, or -1 when not in a duel
     */
    public int getWinTarget(Player player) {
        final Duel duel = player == null ? null : duels.get(player.getUniqueId());
        return duel == null ? -1 : duel.winTarget;
    }

    public double getMaxDistance() {
        return maxDistance;
    }

    // ------------------------------------------------------------------ messaging

    private static String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static String prefix(int winTarget) {
        return "&6[FT" + winTarget + "] &f";
    }

    private void msg(Player player, int winTarget, String message) {
        player.sendMessage(color(prefix(winTarget) + message));
    }

    private void error(Player player, String message) {
        player.sendMessage(color("&c" + message));
    }

    // ------------------------------------------------------------------ requests

    @Nullable
    private String validate(Player player) {
        if (isInDuel(player))
            return "is already in a duel";
        if (!plugin.getFfaWorlds().contains(player.getWorld().getName()))
            return "is not in an FFA world";
        final GameMode mode = player.getGameMode();
        if (mode == GameMode.SPECTATOR || mode == GameMode.CREATIVE)
            return "is in creative/spectator mode";
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user == null)
            return "has no loaded data";
        if (user.isSpectating())
            return "is spectating";
        if (user.isInSpawn())
            return "is in the spawn area";
        if (plugin.getSM().getCombatLogManager().isInCombat(player))
            return "is in combat";
        return null;
    }

    public void request(Player from, Player to, int winTarget) {
        request(from, to, winTarget, true);
    }

    /**
     * @param kbSync whether the KnockbackSync plugin stays enabled for both players during the duel (default true)
     */
    public void request(Player from, Player to, int winTarget, boolean kbSync) {
        if (from.equals(to)) {
            error(from, "You cannot duel yourself.");
            return;
        }
        final String selfProblem = validate(from);
        if (selfProblem != null) {
            error(from, "You " + selfProblem.replace("is ", "are ").replace("has ", "have ") + ".");
            return;
        }
        final String targetProblem = validate(to);
        if (targetProblem != null) {
            error(from, me.pafias.pffa.disguise.DisguiseManager.nameOf(to) + " " + targetProblem + ".");
            return;
        }
        if (!from.getWorld().equals(to.getWorld()) || from.getLocation().distance(to.getLocation()) > maxDistance) {
            error(from, me.pafias.pffa.disguise.DisguiseManager.nameOf(to) + " must be within " + (int) maxDistance + " blocks of you.");
            return;
        }

        // There is only one duel kit (for every /ftN mode): the one named in ft10.kit, or the default (first) kit
        final String configuredKit = plugin.getConfig().getString("ft10.kit", "");
        Kit kit = configuredKit == null || configuredKit.isBlank()
                ? null : plugin.getSM().getKitManager().getKit(configuredKit);
        if (kit == null)
            kit = plugin.getSM().getKitManager().getDefaultKit();
        if (kit == null) {
            error(from, "There is no duel kit available.");
            return;
        }

        final Request request = new Request(from.getUniqueId(), to.getUniqueId(), kit, winTarget, kbSync,
                System.currentTimeMillis() + requestTimeoutSeconds * 1000L);
        requests.put(to.getUniqueId(), request);

        msg(from, winTarget, "Duel request sent to &c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(to) + "&f (First to &e" + winTarget + "&f, KB Sync " + kbSyncLabel(kbSync) + "&f).");
        to.sendMessage(Component.text("[FT" + winTarget + "] ", NamedTextColor.GOLD)
                .append(Component.text(me.pafias.pffa.disguise.DisguiseManager.nameOf(from), NamedTextColor.RED))
                .append(Component.text(" challenged you to a First to " + winTarget + " (KB Sync "
                        + (kbSync ? "on" : "off") + "). ", NamedTextColor.WHITE))
                .append(Component.text("[Accept]", NamedTextColor.GREEN)
                        .clickEvent(ClickEvent.runCommand("/ft" + winTarget + " accept " + me.pafias.pffa.disguise.DisguiseManager.nameOf(from))))
                .append(Component.text(" "))
                .append(Component.text("[Deny]", NamedTextColor.RED)
                        .clickEvent(ClickEvent.runCommand("/ft" + winTarget + " deny " + me.pafias.pffa.disguise.DisguiseManager.nameOf(from)))));

        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (requests.get(to.getUniqueId()) == request) {
                requests.remove(to.getUniqueId());
                final Player f = Bukkit.getPlayer(request.from());
                if (f != null)
                    msg(f, winTarget, "Your duel request to &b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(to) + "&f expired.");
            }
        }, requestTimeoutSeconds * 20L);
    }

    @Nullable
    private Request takeRequest(Player target, @Nullable String fromName) {
        final Request request = requests.get(target.getUniqueId());
        if (request == null || request.expiresAt() < System.currentTimeMillis()) {
            requests.remove(target.getUniqueId());
            error(target, "You have no pending duel requests.");
            return null;
        }
        final Player from = Bukkit.getPlayer(request.from());
        if (fromName != null && (from == null || !from.getName().equalsIgnoreCase(fromName))) {
            error(target, "You have no duel request from " + fromName + ".");
            return null;
        }
        requests.remove(target.getUniqueId());
        if (from == null || !from.isOnline()) {
            error(target, "The challenger is no longer online.");
            return null;
        }
        return request;
    }

    public void accept(Player target, @Nullable String fromName) {
        final Request request = takeRequest(target, fromName);
        if (request == null) return;
        final Player from = Bukkit.getPlayer(request.from());
        final String selfProblem = validate(target);
        if (selfProblem != null) {
            error(target, "You can't duel right now.");
            return;
        }
        final String fromProblem = validate(from);
        if (fromProblem != null) {
            error(target, me.pafias.pffa.disguise.DisguiseManager.nameOf(from) + " " + fromProblem + ".");
            return;
        }
        if (!from.getWorld().equals(target.getWorld()) || from.getLocation().distance(target.getLocation()) > maxDistance) {
            error(target, me.pafias.pffa.disguise.DisguiseManager.nameOf(from) + " is too far away (max " + (int) maxDistance + " blocks).");
            error(from, "The duel was cancelled: you are too far from " + me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + ".");
            return;
        }
        startDuel(from, target, request.kit(), request.winTarget(), request.kbSync());
    }

    public void deny(Player target, @Nullable String fromName) {
        final Request request = takeRequest(target, fromName);
        if (request == null) return;
        msg(target, request.winTarget(), "Duel request denied.");
        final Player from = Bukkit.getPlayer(request.from());
        if (from != null)
            msg(from, request.winTarget(), "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + "&f denied your duel request.");
    }

    // ------------------------------------------------------------------ duel lifecycle

    /**
     * Moves both start points along the line between them so that they are exactly {@code startDistance}
     * blocks apart (8 by default), centered on the middle point. Every round (after each kill) both
     * players are teleported to these points. When there is no room for the full distance the distance is
     * reduced block by block (down to 4) until both spots are free.
     */
    private void spreadStarts(Location[] starts) {
        final Location a = starts[0];
        final Location b = starts[1];
        double dx = b.getX() - a.getX();
        double dz = b.getZ() - a.getZ();
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.01) { // standing on the same spot: use the direction player A is looking at
            final org.bukkit.util.Vector dir = a.getDirection();
            dx = dir.getX();
            dz = dir.getZ();
            len = Math.sqrt(dx * dx + dz * dz);
            if (len < 0.01) {
                dx = 1;
                dz = 0;
                len = 1;
            }
        }
        dx /= len;
        dz /= len;
        final double midX = (a.getX() + b.getX()) / 2;
        final double midZ = (a.getZ() + b.getZ()) / 2;
        final float yawA = (float) Math.toDegrees(Math.atan2(-dx, dz));
        for (double dist = startDistance; dist >= 4; dist -= 1) {
            final double half = dist / 2;
            final Location newA = a.clone();
            final Location newB = b.clone();
            newA.setX(midX - dx * half);
            newA.setZ(midZ - dz * half);
            newB.setX(midX + dx * half);
            newB.setZ(midZ + dz * half);
            final Location standA = findStanding(newA);
            final Location standB = findStanding(newB);
            if (standA == null || standB == null)
                continue;
            standA.setYaw(yawA);
            standB.setYaw(yawA + 180f);
            starts[0] = standA;
            starts[1] = standB;
            return;
        }
    }

    /** A spot at (or at most 3 blocks above/below) {@code loc} with a solid block below and two free blocks above it. */
    @Nullable
    private static Location findStanding(Location loc) {
        for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3}) {
            final Location c = loc.clone().add(0, dy, 0);
            if (!c.getBlock().getType().isSolid()
                    && !c.clone().add(0, 1, 0).getBlock().getType().isSolid()
                    && c.clone().add(0, -1, 0).getBlock().getType().isSolid())
                return c;
        }
        return null;
    }

    private void startDuel(Player a, Player b, Kit kit, int winTarget, boolean kbSync) {
        final Duel duel = new Duel(a, b, kit, winTarget, kbSync);
        duel.starts[0] = a.getLocation().clone();
        duel.starts[1] = b.getLocation().clone();
        if (duel.starts[0].distanceSquared(duel.starts[1]) > 0.01) {
            duel.starts[0].setDirection(duel.starts[1].toVector().subtract(duel.starts[0].toVector()));
            duel.starts[1].setDirection(duel.starts[0].toVector().subtract(duel.starts[1].toVector()));
        }
        duel.previousModes[0] = a.getGameMode();
        duel.previousModes[1] = b.getGameMode();
        duel.starts[0].setPitch(0);
        duel.starts[1].setPitch(0);
        spreadStarts(duel.starts);

        requests.remove(a.getUniqueId());
        requests.remove(b.getUniqueId());
        duels.put(a.getUniqueId(), duel);
        duels.put(b.getUniqueId(), duel);

        for (Player p : duel.players)
            setTabScoreboard(p, false); // TAB must not draw its own sidebar during the duel

        final ScoreboardManager sm = Bukkit.getScoreboardManager();
        for (Player p : duel.players) {
            duel.previousBoards.put(p.getUniqueId(), p.getScoreboard());
            if (sm != null) {
                final Scoreboard board = sm.getNewScoreboard();
                duel.boards.put(p.getUniqueId(), board);
                p.setScoreboard(board);
            }
        }
        // Keep the duel sidebar on screen for the whole duel (other plugins may replace the scoreboard)
        duel.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> keepBoards(duel), 2L, 2L));
        // Refresh the ping lines of the sidebar
        duel.tasks.add(Bukkit.getScheduler().runTaskTimer(plugin, () -> updateBoards(duel), 40L, 40L));
        refreshVisibility(a);
        refreshVisibility(b);

        if (!kbSync)
            for (Player p : duel.players)
                setKbSync(p, false);

        for (Player p : duel.players)
            msg(p, duel.winTarget, "Duel started: &a" + me.pafias.pffa.disguise.DisguiseManager.nameOf(p) + " &fvs &c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(duel.opponent(p)) + "&f. First to &e" + duel.winTarget + "&f wins! KB Sync: " + kbSyncLabel(duel.kbSync));
        startRound(duel);
    }

    private void schedule(Duel duel, long delayTicks, Runnable runnable) {
        duel.tasks.removeIf(BukkitTask::isCancelled);
        duel.tasks.add(Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!duel.ended)
                runnable.run();
        }, delayTicks));
    }

    private void startRound(Duel duel) {
        if (duel.ended) return;
        duel.round++;
        for (Player p : duel.players) {
            prepare(duel, p);
            setTabScoreboard(p, false);
        }
        updateBoards(duel);
        duel.state = State.FIGHT; // the fight starts immediately
    }

    private void prepare(Duel duel, Player p) {
        final int i = duel.index(p);
        restoreMode(duel, p); // back from the short spectator (gm3) phase
        p.teleport(duel.starts[i]);
        p.setVelocity(new org.bukkit.util.Vector(0, 0, 0));
        resetPlayer(p);
        duel.kit.give(p);
        for (Projectile projectile : p.getWorld().getEntitiesByClass(Projectile.class)) {
            if (projectile.getShooter() instanceof Player shooter && duels.get(shooter.getUniqueId()) == duel)
                projectile.remove();
        }
    }

    /**
     * Full health, no saturation, no effects, no fire.
     */
    private void resetPlayer(Player p) {
        for (PotionEffect effect : new ArrayList<>(p.getActivePotionEffects()))
            p.removePotionEffect(effect.getType());
        p.setFireTicks(0);
        p.setFallDistance(0);
        p.setAbsorptionAmount(0);
        p.setHealth(p.getMaxHealth());
        p.setFoodLevel(20);
        p.setSaturation(0);
    }

    private void roundWon(Duel duel, Player loser) {
        if (duel.ended || duel.state != State.FIGHT) return;
        duel.state = State.BETWEEN;
        final Player winner = duel.opponent(loser);
        duel.score[duel.index(winner)]++;
        duel.lastWinner = duel.index(winner);
        recordStats(winner, loser);

        final Location deathSpot = loser.getLocation().clone();
        duel.deathSpots[duel.index(loser)] = deathSpot;
        showDeath(winner, loser, deathSpot); // the one default kill animation + sound (custom /animations are NOT used in duels)

        for (Player p : duel.players) {
            final String scoreLine = scoreLine(duel, p, true);
            msg(p, duel.winTarget, scoreLine); // [FTn] prefix + nicknames and score
            final int mine = duel.score[duel.index(p)];
            final int theirs = duel.score[1 - duel.index(p)];
            final String sub = "&7Score: &f" + mine + " &7- &f" + theirs;
            if (p.equals(winner))
                p.sendTitle(color("&6Round Won"), color(sub), 0, deathDelayTicks, 10);
            else
                p.sendTitle(color("&cYou Died!"), color(sub), 0, deathDelayTicks, 10);
        }
        updateBoards(duel);
        enterSpectator(duel, loser); // no auto-respawn: gm3 for a couple of seconds, like in the video

        if (duel.score[duel.index(winner)] >= duel.winTarget) {
            schedule(duel, deathDelayTicks, () -> finish(duel, winner, null, false));
            return;
        }
        schedule(duel, deathDelayTicks, () -> startRound(duel));
    }

    /** The default kill animation: the loser's body falls over, vanilla death sound. */
    private void showDeath(Player winner, Player loser, Location at) {
        if (!plugin.getConfig().getBoolean("animations.default_death_body", true)) return;
        final List<Player> viewers = new ArrayList<>();
        viewers.add(winner);
        if (visibleToOthers)
            for (Player other : DeathBody.nearby(loser, at, 64))
                if (!other.equals(winner) && !duels.containsKey(other.getUniqueId()))
                    viewers.add(other);
        final boolean shown = DeathBody.spawn(plugin, loser, at, viewers, bodyTicks, true);
        if (!shown)
            winner.playSound(at, Sound.ENTITY_PLAYER_DEATH, SoundCategory.PLAYERS, 1f, 1f);
        loser.playSound(at, Sound.ENTITY_PLAYER_DEATH, SoundCategory.PLAYERS, 1f, 1f);
    }

    /** Puts the loser into spectator mode (gm3) where he fell. If he really died, he is respawned there first. */
    private void enterSpectator(Duel duel, Player p) {
        if (p.isDead()) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (!duel.ended && p.isOnline() && p.isDead())
                    p.spigot().respawn();
            });
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!duel.ended && p.isOnline() && !p.isDead() && duel.state == State.BETWEEN)
                    p.setGameMode(GameMode.SPECTATOR);
            }, 3L);
            return;
        }
        p.setGameMode(GameMode.SPECTATOR);
    }

    private void restoreMode(Duel duel, Player p) {
        if (!p.isOnline() || p.getGameMode() != GameMode.SPECTATOR) return;
        final GameMode previous = duel.previousModes[duel.index(p)];
        p.setGameMode(previous == null || previous == GameMode.SPECTATOR ? GameMode.SURVIVAL : previous);
    }

    /**
     * Every round won in a duel counts as a kill for the winner and a death for the loser.
     */
    private void recordStats(Player winner, Player loser) {
        final User winnerUser = plugin.getSM().getUserManager().getUser(winner);
        final User loserUser = plugin.getSM().getUserManager().getUser(loser);
        if (winnerUser != null)
            winnerUser.addKill();
        if (loserUser != null)
            loserUser.addDeath();
        final me.pafias.pffa.guilds.GuildManager guilds = plugin.getSM().getGuildManager();
        if (guilds != null)
            guilds.recordDeath(winner.getUniqueId(), loser.getUniqueId());
    }

    /**
     * Score line from the point of view of {@code viewer}: "me mine - theirs opponent".
     * The viewer's nickname is green, the opponent's is red. When {@code highlight} is set, the score of
     * whoever won the last round is colored (green if the viewer won it, red if the opponent won it)
     * and the other score is gray.
     */
    private String scoreLine(Duel duel, Player viewer, boolean highlight) {
        final Player opp = duel.opponent(viewer);
        final int self = duel.index(viewer);
        final int mine = duel.score[self];
        final int theirs = duel.score[1 - self];
        final String mineColor = highlight && duel.lastWinner == self ? "&a" : "&7";
        final String theirColor = highlight && duel.lastWinner == 1 - self ? "&c" : "&7";
        return "&a" + me.pafias.pffa.disguise.DisguiseManager.nameOf(viewer) + " " + mineColor + mine + " &f- " + theirColor + theirs + " &c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(opp);
    }

    /**
     * @param winner  the winner of the duel (may be null when the plugin is shutting down)
     * @param skip    a player that is leaving/offline and must not be touched
     * @param forfeit whether the duel ended because somebody left
     */
    private void finish(Duel duel, @Nullable Player winner, @Nullable Player skip, boolean forfeit) {
        if (duel.ended) return;
        duel.ended = true;
        if (winner != null && !forfeit) {
            // Quests and achievements: only duels that were really won count, not forfeits
            try {
                if (plugin.getSM().getQuestManager() != null) plugin.getSM().getQuestManager().onDuelWin(winner);
                if (plugin.getSM().getAchievementManager() != null) plugin.getSM().getAchievementManager().onDuelWin(winner);
            } catch (Throwable t) {
                plugin.getLogger().log(java.util.logging.Level.WARNING, "Duel win hooks failed", t);
            }
        }
        for (BukkitTask task : duel.tasks)
            task.cancel();
        duel.tasks.clear();
        for (Player p : duel.players) {
            duels.remove(p.getUniqueId());
            if (kbSyncDisabled.contains(p.getUniqueId())) {
                if (p.isOnline() && (skip == null || !p.getUniqueId().equals(skip.getUniqueId())))
                    setKbSync(p, true); // give the player their KnockbackSync back
                else
                    kbSyncDisabled.remove(p.getUniqueId()); // offline: the plugin resets its state on rejoin
            }
        }

        for (Player p : duel.players)
            restoreMode(duel, p); // also for the one who is leaving (the gamemode is saved with the player)

        final ScoreboardManager sm = Bukkit.getScoreboardManager();
        for (Player p : duel.players) {
            if (skip != null && p.getUniqueId().equals(skip.getUniqueId()))
                continue;
            if (!p.isOnline())
                continue;
            final Scoreboard previous = duel.previousBoards.get(p.getUniqueId());
            if (previous != null)
                p.setScoreboard(previous);
            else if (sm != null)
                p.setScoreboard(sm.getMainScoreboard());

            setTabScoreboard(p, true);
            p.getInventory().clear();
            resetPlayer(p);
            final Location lobby = plugin.getLobbySpawn();
            if (lobby != null)
                p.teleport(lobby);
            refreshVisibility(p);
            final me.pafias.pffa.settings.SettingsManager settings = plugin.getSM().getSettingsManager();
            final User endUser = plugin.getSM().getUserManager().getUser(p);
            if (endUser != null)
                endUser.setInArena(false); // back in the lobby
            if (settings != null) {
                settings.giveBook(p);
                settings.syncLobbyItems(p);
            }

            if (winner != null) {
                final String personal = scoreLine(duel, p, !forfeit);
                final String text = forfeit
                        ? "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(winner) + "&f won the duel because the opponent left. " + personal
                        : "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(winner) + "&f won the duel! " + personal;
                msg(p, duel.winTarget, text);
                if (p.equals(winner))
                    p.sendTitle(color("&6&lVICTORY"), color(personal), 5, 60, 15);
                else
                    p.sendTitle(color("&c&lDEFEAT"), color(personal), 5, 60, 15);
            } else {
                msg(p, duel.winTarget, "The duel was cancelled.");
            }
        }
        if (skip != null) {
            setTabScoreboard(skip, true);
            refreshVisibility(skip);
        }
    }

    /**
     * Shows/hides the sidebar of the TAB plugin for a player (soft dependency, done via reflection).
     * Does nothing when TAB is not installed or its scoreboard feature is disabled.
     */
    private void setTabScoreboard(Player player, boolean visible) {
        if (Bukkit.getPluginManager().getPlugin("TAB") == null) return;
        try {
            final Class<?> apiClass = Class.forName("me.neznamy.tab.api.TabAPI");
            final Object api = apiClass.getMethod("getInstance").invoke(null);
            final Object tabPlayer = apiClass.getMethod("getPlayer", UUID.class).invoke(api, player.getUniqueId());
            final Object manager = apiClass.getMethod("getScoreboardManager").invoke(api);
            if (tabPlayer == null || manager == null) return;
            final Class<?> tabPlayerClass = Class.forName("me.neznamy.tab.api.TabPlayer");
            final Class<?> managerClass = Class.forName("me.neznamy.tab.api.scoreboard.ScoreboardManager");
            managerClass.getMethod("setScoreboardVisible", tabPlayerClass, boolean.class, boolean.class)
                    .invoke(manager, tabPlayer, visible, false);
        } catch (Throwable ignored) {
            // TAB missing or a different API version: fall back to the plain Bukkit scoreboard only
        }
    }

    /**
     * The given player gives up. The opponent wins.
     */
    public void forfeit(Player player) {
        final Duel duel = duels.get(player.getUniqueId());
        if (duel == null) {
            error(player, "You are not in a duel.");
            return;
        }
        finish(duel, duel.opponent(player), null, true);
    }

    public void shutdown() {
        final Set<Duel> all = new HashSet<>(duels.values());
        for (Duel duel : all)
            finish(duel, null, null, false);
        requests.clear();
    }

    // ------------------------------------------------------------------ KnockbackSync

    private static String kbSyncLabel(boolean on) {
        return on ? "&aON" : "&cOFF";
    }

    /**
     * Turns the KnockbackSync plugin on/off for a single player (soft dependency).
     * KnockbackSync only offers "/knockbacksync toggle <player>", so we remember what we switched off
     * and only toggle when the state really has to change (KnockbackSync is on by default).
     * Does nothing when KnockbackSync is not installed.
     */
    private void setKbSync(Player player, boolean enabled) {
        if (Bukkit.getPluginManager().getPlugin("KnockbackSync") == null) return;
        final UUID id = player.getUniqueId();
        if (enabled) {
            if (!kbSyncDisabled.remove(id)) return; // we did not disable it -> nothing to restore
        } else {
            if (!kbSyncDisabled.add(id)) return; // already disabled by us
        }
        Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "knockbacksync toggle " + player.getName());
    }

    // ------------------------------------------------------------------ scoreboard

    private void keepBoards(Duel duel) {
        if (duel.ended) return;
        boolean broken = false;
        for (Player p : duel.players) {
            final Scoreboard board = duel.boards.get(p.getUniqueId());
            if (board == null || !p.isOnline()) continue;
            if (p.getScoreboard() != board)
                p.setScoreboard(board);
            final Objective objective = board.getObjective(OBJECTIVE);
            if (objective == null || board.getObjective(DisplaySlot.SIDEBAR) != objective)
                broken = true;
        }
        if (broken)
            updateBoards(duel);
    }

    /**
     * Green "FFA PvP" sidebar:
     * <pre>
     *  FFA PvP
     *  ------------
     *  Score: 0 - 2
     *    1st to 3!
     *
     *  Ping
     *   • You: 12 ms
     *   • Them: 13 ms
     *
     *  eu.ffa.gg
     *  ------------
     * </pre>
     */
    private void updateBoards(Duel duel) {
        if (duel.ended) return;
        for (Player p : duel.players) {
            final Scoreboard board = duel.boards.get(p.getUniqueId());
            if (board == null || !p.isOnline()) continue;

            Objective objective = board.getObjective(OBJECTIVE);
            if (objective == null)
                objective = board.registerNewObjective(OBJECTIVE, Criteria.DUMMY,
                        Component.text(SCOREBOARD_TITLE, NamedTextColor.GREEN, TextDecoration.BOLD));
            if (board.getObjective(DisplaySlot.SIDEBAR) != objective)
                objective.setDisplaySlot(DisplaySlot.SIDEBAR);

            final Player opp = duel.opponent(p);
            final int mine = duel.score[duel.index(p)];
            final int theirs = duel.score[duel.index(opp)];

            // every entry of a sidebar must be unique, so the blank/separator lines differ in their invisible suffix
            final String[] lines = {
                    "&7&m                      &r",                              // separator
                    "&f&lScore: &a" + mine + " &7- &c" + theirs,
                    "  &71st to " + duel.winTarget + "!",
                    "&r ",
                    "&f&lPing",
                    " &f\u2022 You: &a" + p.getPing() + " ms",
                    " &f\u2022 Them: &c" + opp.getPing() + " ms",
                    "&r  ",
                    "&7" + SCOREBOARD_FOOTER,
                    "&7&m                      &r&r"                            // separator
            };

            // update in place (no flicker): drop stale entries, then (re)set every line
            final Set<String> wanted = new HashSet<>();
            for (int k = 0; k < lines.length; k++) {
                final String line = color(lines[k]);
                wanted.add(line);
                final var score = objective.getScore(line);
                final int value = lines.length - k;
                if (!score.isScoreSet() || score.getScore() != value)
                    score.setScore(value);
            }
            for (String entry : new ArrayList<>(board.getEntries()))
                if (!wanted.contains(entry))
                    board.resetScores(entry);
        }
    }

    // ------------------------------------------------------------------ visibility

    private boolean canSeeEachOther(Player x, Player y) {
        final Duel dx = duels.get(x.getUniqueId());
        final Duel dy = duels.get(y.getUniqueId());
        if (dx == null && dy == null) return true;
        return dx != null && dx == dy;
    }

    /**
     * Whether {@code viewer} should see {@code target} on screen.
     * Visibility is one-directional: players outside of a duel can watch the duelists,
     * but the duelists do not see the spectators (so they stay focused on each other).
     */
    private boolean canSee(Player viewer, Player target) {
        final Duel dv = duels.get(viewer.getUniqueId());
        final Duel dt = duels.get(target.getUniqueId());
        if (dv == null && dt == null) return true;
        if (dv != null && dv == dt) return true;
        // somebody who is not in a duel looks at a duelist
        return dv == null && visibleToOthers;
    }

    /** Public view of the duel visibility rules (used by /disguise so it never shows a duelist to somebody who must not see them). */
    public boolean shouldSee(Player viewer, Player target) {
        return canSee(viewer, target);
    }

    private void setVisible(Player viewer, Player target, boolean visible) {
        if (visible)
            viewer.showPlayer(plugin, target);
        else
            viewer.hidePlayer(plugin, target);
    }

    private void updatePair(Player x, Player y) {
        setVisible(x, y, canSee(x, y));
        setVisible(y, x, canSee(y, x));
    }

    private void refreshVisibility(Player player) {
        if (!player.isOnline()) return;
        for (Player other : Bukkit.getOnlinePlayers())
            if (!other.equals(player))
                updatePair(player, other);
    }

    // ------------------------------------------------------------------ listeners

    @Nullable
    private static Player resolveAttacker(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent byEntity)) return null;
        final Entity damager = byEntity.getDamager();
        if (damager instanceof Player player) return player;
        if (damager instanceof Projectile projectile && projectile.getShooter() instanceof Player shooter)
            return shooter;
        return null;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player victim)) return;
        final Duel duel = duels.get(victim.getUniqueId());

        final Player attacker = resolveAttacker(event);
        if (attacker != null && !attacker.equals(victim)) {
            final Duel attackerDuel = duels.get(attacker.getUniqueId());
            if (duel == null && attackerDuel == null) return; // normal FFA fight
            if (duel != attackerDuel) { // somebody tries to interfere with a duel
                event.setCancelled(true);
                return;
            }
        }
        if (duel == null) return;

        if (duel.state != State.FIGHT) {
            event.setCancelled(true);
            return;
        }
        if (event.isCancelled()) return;
        if (event.getFinalDamage() >= victim.getHealth()) {
            event.setCancelled(true);
            roundWon(duel, victim);
        }
    }

    /**
     * Safety net for deaths that are not caused by damage (e.g. /kill from console).
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        final Player victim = event.getEntity();
        final Duel duel = duels.get(victim.getUniqueId());
        if (duel == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        event.setKeepInventory(true);
        event.setKeepLevel(true);
        event.deathMessage(null);
        if (duel.state == State.FIGHT) {
            roundWon(duel, victim); // respawns him at the place of death in gm3 (see enterSpectator)
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (victim.isDead())
                    victim.spigot().respawn();
            });
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onRespawn(PlayerRespawnEvent event) {
        final Duel duel = duels.get(event.getPlayer().getUniqueId());
        if (duel == null) return;
        final int i = duel.index(event.getPlayer());
        final Location spot = duel.state == State.BETWEEN && duel.deathSpots[i] != null ? duel.deathSpots[i] : duel.starts[i];
        event.setRespawnLocation(spot);
    }

    /** In gm3 the loser must not use the spectator menu / click on players to teleport away. */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onSpectatorTeleport(PlayerTeleportEvent event) {
        if (event.getCause() == PlayerTeleportEvent.TeleportCause.SPECTATE && isInDuel(event.getPlayer()))
            event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        final Player player = event.getPlayer();
        requests.remove(player.getUniqueId());
        requests.values().removeIf(r -> r.from().equals(player.getUniqueId()));
        final Duel duel = duels.get(player.getUniqueId());
        if (duel != null)
            finish(duel, duel.opponent(player), player, true);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        final Player joined = event.getPlayer();
        for (Duel duel : new HashSet<>(duels.values()))
            for (Player p : duel.players)
                if (!p.equals(joined))
                    updatePair(joined, p);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!isInDuel(event.getPlayer())) return;
        String label = event.getMessage().substring(1).split(" ")[0].toLowerCase(Locale.ROOT);
        if (label.contains(":"))
            label = label.substring(label.indexOf(':') + 1);
        if (allowedCommands.contains(label) || label.matches("ft\\d+")) return; // /ft3, /ft5, /ft10 ... always allowed
        event.setCancelled(true);
        error(event.getPlayer(), "You cannot use this command during a duel. Use /ft" + getWinTarget(event.getPlayer()) + " leave to forfeit.");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncPlayerChatEvent event) {
        if (!isolateChat) return;
        final Player sender = event.getPlayer();
        if (duels.isEmpty()) return;
        event.getRecipients().removeIf(recipient -> !recipient.equals(sender) && !canSeeEachOther(sender, recipient));
    }

}
