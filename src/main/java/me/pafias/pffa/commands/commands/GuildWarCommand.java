package me.pafias.pffa.commands.commands;

import me.pafias.pffa.guilds.war.GuildWarManager;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** /guildwar: menu | challenge &lt;guild&gt; [minutes] | accept | deny | forfeit | top | admin | stop &lt;guild&gt; */
public class GuildWarCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public GuildWarCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static void reply(CommandSender sender, String error, String ok) {
        sender.sendMessage(CC.t(error != null ? "&c" + error : ok));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final GuildWarManager manager = plugin.getSM().getGuildWarManager();
        if (manager == null) {
            sender.sendMessage(CC.t("&cGuild wars are unavailable right now."));
            return true;
        }
        final String arg = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        if (arg.equals("stop")) {
            if (!sender.hasPermission(GuildWarManager.ADMIN_PERMISSION)) {
                sender.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(CC.t("&cUsage: /guildwar stop <guild>"));
                return true;
            }
            sender.sendMessage(CC.t(manager.stop(args[1]) ? "&aWar stopped." : "&cThat guild is not in a war."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        switch (arg) {
            case "challenge", "c" -> {
                if (args.length < 2) {
                    player.sendMessage(CC.t("&cUsage: /guildwar challenge <guild> [minutes]"));
                    return true;
                }
                int minutes = 10;
                if (args.length >= 3) {
                    try {
                        minutes = Integer.parseInt(args[2]);
                    } catch (NumberFormatException ex) {
                        player.sendMessage(CC.t("&cThe length must be a number of minutes."));
                        return true;
                    }
                }
                reply(player, manager.challenge(player, args[1], minutes), "&c[GuildWar] &fChallenge sent.");
            }
            case "accept" -> reply(player, manager.accept(player), "&c[GuildWar] &fAccepted.");
            case "deny", "decline" -> reply(player, manager.deny(player), "&c[GuildWar] &fDeclined.");
            case "forfeit", "surrender" -> reply(player, manager.forfeit(player), "&c[GuildWar] &fYou gave up.");
            case "top", "leaderboard" -> manager.openTop(player);
            case "admin" -> {
                if (!player.hasPermission(GuildWarManager.ADMIN_PERMISSION)) player.sendMessage(CC.t("&cNo permission."));
                else manager.openAdmin(player);
            }
            default -> manager.openMenu(player);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(List.of("challenge", "accept", "deny", "forfeit", "top"));
            if (sender.hasPermission(GuildWarManager.ADMIN_PERMISSION)) options.addAll(List.of("admin", "stop"));
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("challenge") || args[0].equalsIgnoreCase("stop"))) {
            final var guilds = plugin.getSM().getGuildManager();
            if (guilds != null) guilds.getGuilds().forEach(g -> options.add(g.getName()));
        }
        final String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
