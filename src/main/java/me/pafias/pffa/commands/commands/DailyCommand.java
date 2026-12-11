package me.pafias.pffa.commands.commands;

import me.pafias.pffa.daily.AdventManager;
import me.pafias.pffa.daily.DailyManager;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** /daily [admin] and /advent [admin] */
public class DailyCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public DailyCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        final boolean admin = args.length > 0 && args[0].equalsIgnoreCase("admin");
        if (command.getName().equalsIgnoreCase("advent")) {
            final AdventManager advent = plugin.getSM().getAdventManager();
            if (advent == null) {
                player.sendMessage(CC.t("&cThe advent calendar is unavailable right now."));
                return true;
            }
            if (admin) {
                if (!player.hasPermission(AdventManager.ADMIN_PERMISSION)) player.sendMessage(CC.t("&cNo permission."));
                else advent.openAdmin(player);
            } else {
                advent.openMenu(player);
            }
            return true;
        }
        final DailyManager daily = plugin.getSM().getDailyManager();
        if (daily == null) {
            player.sendMessage(CC.t("&cDaily rewards are unavailable right now."));
            return true;
        }
        if (admin) {
            if (!player.hasPermission(DailyManager.ADMIN_PERMISSION)) player.sendMessage(CC.t("&cNo permission."));
            else daily.openAdmin(player);
        } else {
            daily.openMenu(player);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        return args.length == 1 && sender.hasPermission(DailyManager.ADMIN_PERMISSION) ? List.of("admin") : List.of();
    }
}
