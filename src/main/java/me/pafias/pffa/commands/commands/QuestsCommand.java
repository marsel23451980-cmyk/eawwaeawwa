package me.pafias.pffa.commands.commands;

import me.pafias.pffa.pFFA;
import me.pafias.pffa.quests.QuestManager;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/** /quests [admin | claim | reroll daily|weekly] */
public class QuestsCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public QuestsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final QuestManager manager = plugin.getSM().getQuestManager();
        if (manager == null) {
            sender.sendMessage(CC.t("&cQuests are unavailable right now."));
            return true;
        }
        final String arg = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        if (arg.equals("reroll")) {
            if (!sender.hasPermission(QuestManager.ADMIN_PERMISSION)) {
                sender.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            if (args.length < 2 || !(args[1].equalsIgnoreCase("daily") || args[1].equalsIgnoreCase("weekly"))) {
                sender.sendMessage(CC.t("&cUsage: /quests reroll <daily|weekly>"));
                return true;
            }
            manager.reroll(QuestManager.Period.valueOf(args[1].toUpperCase(Locale.ROOT)));
            sender.sendMessage(CC.t("&aNew quests picked."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        switch (arg) {
            case "admin" -> {
                if (!player.hasPermission(QuestManager.ADMIN_PERMISSION)) {
                    player.sendMessage(CC.t("&cNo permission."));
                    return true;
                }
                manager.openAdmin(player, 0);
            }
            case "claim" -> {
                final int claimed = manager.claimAll(player);
                if (claimed == 0) player.sendMessage(CC.t("&cNothing to claim right now."));
            }
            default -> manager.openMenu(player);
        }
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (!sender.hasPermission(QuestManager.ADMIN_PERMISSION)) return args.length == 1 ? List.of("claim") : List.of();
        if (args.length == 1) return List.of("admin", "claim", "reroll");
        if (args.length == 2 && args[0].equalsIgnoreCase("reroll")) return List.of("daily", "weekly");
        return List.of();
    }
}
