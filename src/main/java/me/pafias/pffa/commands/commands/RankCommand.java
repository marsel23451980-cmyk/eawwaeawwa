package me.pafias.pffa.commands.commands;

import me.pafias.pffa.donate.DonateManager;
import me.pafias.pffa.pFFA;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * /rank, /donate           - menu with 3 donates (click = Discord link in the chat)
 * /rank admin              - admin panel (operators only)
 * /rank setname &lt;1-3&gt; &lt;text&gt;   - change a donate's name (operators only)
 * /rank setdesc &lt;1-3&gt; &lt;text&gt;   - change a donate's description, '|' = new line (operators only)
 * /rank setlink &lt;url&gt;         - change the Discord link (operators only)
 */
public class RankCommand implements CommandExecutor, TabExecutor {

    private static final String PREFIX = "&6[Donate] &f";

    private final pFFA plugin;

    public RankCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final DonateManager manager = plugin.getSM().getDonateManager();
        if (manager == null) {
            sender.sendMessage(ChatColor.RED + "Donates are unavailable right now.");
            return true;
        }
        final String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);

        switch (sub) {
            case "" -> {
                if (sender instanceof Player player) manager.openMenu(player);
                else sender.sendMessage(ChatColor.RED + "Players only.");
            }
            case "admin", "panel" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Players only.");
                } else if (!player.isOp()) {
                    sender.sendMessage(c("&cAdmins only."));
                } else {
                    manager.openAdminPanel(player);
                }
            }
            case "setname", "setdesc", "setlink" -> {
                if (!sender.isOp()) {
                    sender.sendMessage(c("&cAdmins only."));
                    return true;
                }
                edit(sender, manager, sub, args);
            }
            default -> {
                if (sender instanceof Player player) manager.openMenu(player);
                else sender.sendMessage(ChatColor.RED + "Players only.");
            }
        }
        return true;
    }

    private void edit(CommandSender sender, DonateManager manager, String sub, String[] args) {
        if (sub.equals("setlink")) {
            if (args.length < 2 || !manager.setLink(args[1]))
                sender.sendMessage(c("&cUsage: /rank setlink https://discord.gg/..."));
            else
                sender.sendMessage(c(PREFIX + "Link saved."));
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(c("&cUsage: /rank " + sub + " <1-" + DonateManager.DONATE_COUNT + "> <text>"));
            return;
        }
        final int id;
        try {
            id = Integer.parseInt(args[1]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(c("&cDonate number: 1-" + DonateManager.DONATE_COUNT));
            return;
        }
        final String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
        final boolean ok = sub.equals("setname") ? manager.setName(id, text) : manager.setDescription(id, text);
        sender.sendMessage(c(ok ? PREFIX + "Saved." : "&cNo such donate (1-" + DonateManager.DONATE_COUNT + ")."));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.isOp() || args.length != 1) return Collections.emptyList();
        final String lower = args[0].toLowerCase(Locale.ROOT);
        return List.of("admin", "setname", "setdesc", "setlink").stream().filter(s -> s.startsWith(lower)).toList();
    }

}
