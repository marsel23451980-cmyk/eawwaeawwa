package me.pafias.pffa.commands.commands;

import me.pafias.pffa.objects.User;
import me.pafias.pffa.pFFA;
import me.pafias.pffa.settings.SettingsGui;
import me.pafias.pffa.settings.SettingsManager;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

/** /settings (player menu) and /settingsadmin (admin menu). */
public class SettingsCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public SettingsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cOnly players."));
            return true;
        }
        final SettingsManager settings = plugin.getSM().getSettingsManager();
        if (settings == null) {
            sender.sendMessage(CC.t("&cSettings are unavailable."));
            return true;
        }
        if (command.getName().equalsIgnoreCase("cosmetic")) {
            final User u = plugin.getSM().getUserManager().getUser(player);
            if (u != null && u.isInDuel()) {
                sender.sendMessage(CC.t("&cYou cannot do that during a duel."));
                return true;
            }
            settings.getGui().openCosmeticMenu(player);
            return true;
        }
        if (command.getName().equalsIgnoreCase("settingsadmin")) {
            if (!player.hasPermission(SettingsGui.ADMIN_PERMISSION)) {
                sender.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            settings.getGui().openAdminMenu(player);
            return true;
        }
        final User user = plugin.getSM().getUserManager().getUser(player);
        if (user != null && user.isInDuel()) {
            sender.sendMessage(CC.t("&cYou cannot do that during a duel."));
            return true;
        }
        settings.getGui().openPlayerMenu(player);
        return true;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        return Collections.emptyList();
    }
}
