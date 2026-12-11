package me.pafias.pffa.commands.commands;

import me.pafias.pffa.duel.DuelManager;
import me.pafias.pffa.pFFA;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * One executor for every "first to N" duel command: /ft3, /ft5, /ft10, /ft15, /ft20, /ft50.
 * <p>
 * /ftN &lt;player&gt; [kb sync on|off] - challenge a player within range to a first-to-N duel;
 * the optional on/off toggles the KnockbackSync plugin for the duel (default: on)
 * /ftN accept [player] | deny [player] | leave
 * <p>
 * accept / deny / leave work the same in every variant: they act on the pending request
 * (whatever its N is) or on the duel the player is currently in.
 */
public class FtCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;
    private final String name;
    private final int winTarget;

    public FtCommand(pFFA plugin, String name, int winTarget) {
        this.plugin = plugin;
        this.name = name;
        this.winTarget = Math.max(1, winTarget);
    }

    private void usage(CommandSender sender, DuelManager duelManager) {
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&',
                "&6[FT" + winTarget + "] &fFirst to " + winTarget + " duel (range: " + (int) duelManager.getMaxDistance() + " blocks)"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&3/" + name + " <player> [kb sync on|off] &9- Challenge a nearby player"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&7KB Sync = KnockbackSync (lag-compensated knockback). Default: on. Example: &f/" + name + " Steve kb sync off"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&3/" + name + " accept [player] &9- Accept a challenge"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&3/" + name + " deny [player] &9- Deny a challenge"));
        sender.sendMessage(ChatColor.translateAlternateColorCodes('&', "&3/" + name + " leave &9- Forfeit your current duel"));
    }

    /**
     * Parses everything after the player name: "kb sync on", "kb sync off", also the short forms
     * "kbsync on", "kb on" and just "on"/"off". Returns null when it cannot be understood.
     */
    @Nullable
    private static Boolean parseKbSync(String[] args) {
        for (int i = 1; i < args.length - 1; i++) {
            final String word = args[i].toLowerCase(Locale.ROOT);
            if (!word.equals("kb") && !word.equals("sync") && !word.equals("kbsync")) return null;
        }
        return parseOnOff(args[args.length - 1]);
    }

    @Nullable
    private static Boolean parseOnOff(String s) {
        return switch (s.toLowerCase(Locale.ROOT)) {
            case "on", "true", "yes", "1" -> Boolean.TRUE;
            case "off", "false", "no", "0" -> Boolean.FALSE;
            default -> null;
        };
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players.");
            return true;
        }
        final DuelManager duelManager = plugin.getSM().getDuelManager();
        if (duelManager == null) {
            sender.sendMessage(ChatColor.RED + "Duels are not available right now.");
            return true;
        }
        if (args.length == 0) {
            usage(sender, duelManager);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "accept" -> duelManager.accept(player, args.length > 1 ? args[1] : null);
            case "deny", "decline" -> duelManager.deny(player, args.length > 1 ? args[1] : null);
            case "leave", "forfeit", "quit" -> duelManager.forfeit(player);
            default -> {
                final Player target = plugin.getServer().getPlayerExact(args[0]);
                if (target == null || !player.canSee(target)) {
                    player.sendMessage(ChatColor.RED + "Player not found.");
                    return true;
                }
                boolean kbSync = true; // KB Sync is on unless the player explicitly says "off"
                if (args.length > 1) {
                    final Boolean parsed = parseKbSync(args);
                    if (parsed == null) {
                        player.sendMessage(ChatColor.RED + "Usage: /" + name + " " + args[0] + " kb sync <on|off>");
                        return true;
                    }
                    kbSync = parsed;
                }
                duelManager.request(player, target, winTarget, kbSync);
            }
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!(sender instanceof Player player)) return Collections.emptyList();
        final DuelManager duelManager = plugin.getSM().getDuelManager();
        if (args.length == 1) {
            final String arg = args[0].toLowerCase(Locale.ROOT);
            final List<String> list = new ArrayList<>();
            for (String s : List.of("accept", "deny", "leave"))
                if (s.startsWith(arg)) list.add(s);
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (p.equals(player) || !player.canSee(p)) continue;
                if (duelManager != null && (!p.getWorld().equals(player.getWorld())
                        || p.getLocation().distance(player.getLocation()) > duelManager.getMaxDistance())) continue;
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(arg)) list.add(p.getName());
            }
            return list;
        }
        if (args.length == 2) {
            final String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("accept") || first.equals("deny") || first.equals("decline")
                    || first.equals("leave") || first.equals("forfeit") || first.equals("quit"))
                return Collections.emptyList();
            final String arg = args[1].toLowerCase(Locale.ROOT);
            final List<String> list = new ArrayList<>();
            if ("kb".startsWith(arg)) list.add("kb");
            return list;
        }
        if (args.length == 3 && args[1].equalsIgnoreCase("kb")) {
            return "sync".startsWith(args[2].toLowerCase(Locale.ROOT)) ? List.of("sync") : Collections.emptyList();
        }
        if (args.length == 4 && args[1].equalsIgnoreCase("kb") && args[2].equalsIgnoreCase("sync")) {
            final String arg = args[3].toLowerCase(Locale.ROOT);
            final List<String> list = new ArrayList<>();
            for (String s : List.of("on", "off"))
                if (s.startsWith(arg)) list.add(s);
            return list;
        }
        return Collections.emptyList();
    }

}
