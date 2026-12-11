package me.pafias.pffa.commands.commands;

import me.pafias.pffa.achievements.AchievementManager;
import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.OfflinePlayer;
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

/** /achievements [admin | grant &lt;player&gt; &lt;id&gt; | reset &lt;player&gt; &lt;id&gt;] */
public class AchievementsCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public AchievementsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final AchievementManager manager = plugin.getSM().getAchievementManager();
        if (manager == null) {
            sender.sendMessage(CC.t("&cAchievements are unavailable right now."));
            return true;
        }
        final String arg = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);
        if (arg.equals("grant") || arg.equals("reset")) {
            if (!sender.hasPermission(AchievementManager.ADMIN_PERMISSION)) {
                sender.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage(CC.t("&cUsage: /achievements " + arg + " <player> <id>"));
                return true;
            }
            final AchievementManager.Achievement achievement = manager.get(args[2]);
            if (achievement == null) {
                sender.sendMessage(CC.t("&cNo such achievement."));
                return true;
            }
            if (arg.equals("grant")) {
                final Player online = plugin.getServer().getPlayerExact(args[1]);
                if (online == null) {
                    sender.sendMessage(CC.t("&cThe player must be online."));
                    return true;
                }
                sender.sendMessage(CC.t(manager.unlock(online, achievement, true) ? "&aGranted." : "&cThey have it already."));
            } else {
                final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(CC.t("&cPlayer not found."));
                    return true;
                }
                manager.reset(target.getUniqueId(), achievement.id);
                sender.sendMessage(CC.t("&aReset (rewards already given stay)."));
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        if (arg.equals("admin")) {
            if (!player.hasPermission(AchievementManager.ADMIN_PERMISSION)) {
                player.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            manager.openAdmin(player, 0);
            return true;
        }
        manager.openMenu(player, 0);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final List<String> options = new ArrayList<>();
        final AchievementManager manager = plugin.getSM().getAchievementManager();
        if (manager == null || !sender.hasPermission(AchievementManager.ADMIN_PERMISSION)) return List.of();
        if (args.length == 1) options.addAll(List.of("admin", "grant", "reset"));
        else if (args.length == 2) plugin.getServer().getOnlinePlayers().forEach(p -> options.add(p.getName()));
        else if (args.length == 3) manager.all().forEach(a -> options.add(a.id));
        final String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
