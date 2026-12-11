package me.pafias.pffa.commands.commands;

import me.pafias.pffa.disguise.DisguiseManager;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * /disguise: random nickname + random skin (again: a new one). /undisguise: back to normal.
 */
public class DisguiseCommand implements CommandExecutor {

    private final pFFA plugin;
    private final Map<UUID, Long> lastUse = new HashMap<>();
    private final Set<UUID> working = new HashSet<>();
    /** Times (millis) of the successful changes per player in the last hour (disguise.max_changes_per_hour). */
    private final Map<UUID, java.util.ArrayDeque<Long>> changes = new HashMap<>();

    public DisguiseCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cOnly players."));
            return true;
        }
        final DisguiseManager manager = plugin.getSM().getDisguiseManager();
        if (manager == null || !manager.isAvailable()) {
            player.sendMessage(CC.t("&cDisguise is not available on this server."));
            return true;
        }

        // /disguise whois <name> | list : for staff (ffa.disguise.see)
        if (command.getName().equalsIgnoreCase("disguise") && args.length >= 1
                && (args[0].equalsIgnoreCase("whois") || args[0].equalsIgnoreCase("list"))) {
            if (!player.hasPermission("ffa.disguise.see")) {
                player.sendMessage(CC.t("&cYou do not have permission to do that."));
                return true;
            }
            if (args[0].equalsIgnoreCase("list")) {
                final Collection<DisguiseManager.Disguise> all = manager.all();
                if (all.isEmpty()) {
                    player.sendMessage(CC.t("&7Nobody is disguised right now."));
                    return true;
                }
                player.sendMessage(CC.t("&6Disguised players (" + all.size() + "):"));
                for (final DisguiseManager.Disguise d : all)
                    player.sendMessage(CC.t("&e" + d.fakeName() + " &7= &f" + d.realName()));
                return true;
            }
            if (args.length < 2) {
                player.sendMessage(CC.t("&c/disguise whois <nickname|real name>"));
                return true;
            }
            DisguiseManager.Disguise found = manager.getByFakeName(args[1]);
            if (found == null) found = manager.getByRealName(args[1]);
            if (found == null)
                player.sendMessage(CC.t("&7" + args[1] + " is not disguised."));
            else
                player.sendMessage(CC.t("&e" + found.fakeName() + " &7is &f" + found.realName() + " &7(" + found.realUuid() + ")"));
            return true;
        }

        // A disguise change makes the player vanish for a moment for everybody: not while fighting
        if (plugin.getConfig().getBoolean("disguise.block_in_combat", true)) {
            final me.pafias.pffa.combatlog.CombatLogManager combat = plugin.getSM().getCombatLogManager();
            final me.pafias.pffa.duel.DuelManager duels = plugin.getSM().getDuelManager();
            if ((combat != null && combat.isInCombat(player)) || (duels != null && duels.isInDuel(player))) {
                player.sendMessage(CC.t("&cYou cannot change your disguise during combat or a duel."));
                return true;
            }
        }

        if (command.getName().equalsIgnoreCase("undisguise")) {
            if (manager.undisguise(player))
                player.sendMessage(CC.t("&aYou are no longer disguised."));
            else
                player.sendMessage(CC.t("&cYou are not disguised."));
            return true;
        }

        // /disguise <nickname>: staff choose the nickname themselves
        final String chosen = command.getName().equalsIgnoreCase("disguise") && args.length >= 1 ? args[0] : null;
        if (chosen != null) {
            if (!player.hasPermission("ffa.disguise.set")) {
                player.sendMessage(CC.t("&cYou do not have permission to choose a nickname."));
                return true;
            }
            final String problem = manager.nicknameProblem(player, chosen);
            if (problem != null) {
                player.sendMessage(CC.t("&c" + problem));
                return true;
            }
        }

        if (working.contains(player.getUniqueId())) {
            player.sendMessage(CC.t("&cPlease wait, your new identity is being generated..."));
            return true;
        }
        final long cooldownMillis = Math.max(0, plugin.getConfig().getInt("disguise.cooldown_seconds", 5)) * 1000L;
        final long now = System.currentTimeMillis();
        lastUse.values().removeIf(time -> now - time > cooldownMillis); // players who left are not kept forever
        changes.values().removeIf(times -> times.isEmpty() || now - times.peekLast() > 3_600_000L);
        final Long last = lastUse.get(player.getUniqueId());
        if (last != null && now - last < cooldownMillis) {
            final long left = (cooldownMillis - (now - last) + 999) / 1000;
            player.sendMessage(CC.t("&cPlease wait " + left + "s before changing your disguise again."));
            return true;
        }

        final int maxPerHour = plugin.getConfig().getInt("disguise.max_changes_per_hour", 20);
        if (maxPerHour > 0 && !player.hasPermission("ffa.disguise.bypass")) {
            final java.util.ArrayDeque<Long> times = changes.computeIfAbsent(player.getUniqueId(), k -> new java.util.ArrayDeque<>());
            while (!times.isEmpty() && now - times.peekFirst() > 3_600_000L) times.pollFirst();
            if (times.size() >= maxPerHour) {
                final long minutes = (3_600_000L - (now - times.peekFirst()) + 59_999L) / 60_000L;
                player.sendMessage(CC.t("&cYou changed your disguise too often. Try again in " + minutes + " min."));
                return true;
            }
        }

        lastUse.put(player.getUniqueId(), now);
        working.add(player.getUniqueId());
        player.sendMessage(CC.t("&7Generating a new identity..."));
        final java.util.function.Consumer<DisguiseManager.Disguise> done = disguise -> {
            working.remove(player.getUniqueId());
            if (!player.isOnline()) return;
            if (disguise == null) {
                lastUse.remove(player.getUniqueId());
                player.sendMessage(CC.t("&cCould not find a free nickname right now. Try again in a moment."));
                return;
            }
            changes.computeIfAbsent(player.getUniqueId(), k -> new java.util.ArrayDeque<>()).addLast(System.currentTimeMillis());
            player.sendMessage(CC.t("&aYou are now disguised as &f" + disguise.fakeName() + "&a. Your real name is hidden."));
            player.sendMessage(CC.t("&7Use &f/disguise &7again for another identity, &f/undisguise &7to turn it off."));
        };
        if (chosen != null) manager.disguiseAs(player, chosen, done);
        else manager.disguise(player, done);
        return true;
    }

}
