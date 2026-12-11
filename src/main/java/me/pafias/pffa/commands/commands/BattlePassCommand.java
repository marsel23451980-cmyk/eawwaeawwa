package me.pafias.pffa.commands.commands;

import me.pafias.pffa.battlepass.BattlePassManager;
import me.pafias.pffa.battlepass.BattlePassManager.Track;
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
 * /bp, /battlepass, /free   - open the battle pass (/free opens the free page)
 * /bp free | premium        - open a page
 * /bp claim                 - claim every reward you can claim (free page + premium page)
 * /bp admin                 - admin panel (ffa.battlepass.admin)
 * /bp reload                - re-read battlepass.yml (ffa.battlepass.admin)
 */
public class BattlePassCommand implements CommandExecutor, TabExecutor {

    private static final String PREFIX = "&6[BattlePass] &f";

    private final pFFA plugin;

    public BattlePassCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final BattlePassManager manager = plugin.getSM().getBattlePassManager();
        if (manager == null) {
            sender.sendMessage(ChatColor.RED + "The battle pass is unavailable right now.");
            return true;
        }
        final String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);

        if (sub.equals("reload")) {
            if (!sender.hasPermission(BattlePassManager.ADMIN_PERMISSION)) {
                sender.sendMessage(c("&cAdmins only."));
                return true;
            }
            manager.reload();
            sender.sendMessage(c(PREFIX + "battlepass.yml reloaded."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }

        switch (sub) {
            case "admin", "panel", "edit" -> {
                if (!player.hasPermission(BattlePassManager.ADMIN_PERMISSION))
                    player.sendMessage(c("&cAdmins only."));
                else
                    manager.openAdmin(player, Track.FREE);
            }
            case "premium", "vip" -> manager.openMenu(player, Track.PREMIUM);
            case "claim", "all" -> {
                manager.claimAll(player, Track.FREE);
                if (manager.isPremium(player)) manager.claimAll(player, Track.PREMIUM);
            }
            default -> manager.openMenu(player, Track.FREE); // "", "free", /free, anything else
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length != 1) return Collections.emptyList();
        final List<String> options = new ArrayList<>(List.of("free", "premium", "claim"));
        if (sender.hasPermission(BattlePassManager.ADMIN_PERMISSION)) options.addAll(List.of("admin", "reload"));
        final String lower = args[0].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.startsWith(lower)).toList();
    }

}
