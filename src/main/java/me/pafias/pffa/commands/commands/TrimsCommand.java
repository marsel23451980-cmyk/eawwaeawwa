package me.pafias.pffa.commands.commands;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.pFFA;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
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
 * /trims - opens the armor trim menu (locked patterns are shown but cannot be chosen).
 * /trims remove - takes the trim off.
 * /trims give|take &lt;player&gt; &lt;trim&gt; - give or take one pattern (ffa.trims.admin).
 */
public class TrimsCommand implements TabExecutor {

    private static final String ADMIN = "ffa.trims.admin";

    private final pFFA plugin;

    public TrimsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
        if (cosmetics == null) {
            sender.sendMessage(ChatColor.RED + "Cosmetics are not available right now.");
            return true;
        }
        final String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("give") || sub.equals("take")) {
            admin(sender, cosmetics, sub, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players. Console: /trims give|take <player> <trim>");
            return true;
        }
        if (sub.equals("remove") || sub.equals("clear") || sub.equals("none")) {
            cosmetics.clearTrim(player);
            return true;
        }
        cosmetics.openTrimMenu(player);
        return true;
    }

    private void admin(CommandSender sender, CosmeticsManager cosmetics, String sub, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(c("&c/trims " + sub + " <player> <trim>"));
            sender.sendMessage(c("&7Trims: &f" + String.join(", ", cosmetics.trimNames())));
            return;
        }
        final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(c("&cPlayer not found (they must have joined before)."));
            return;
        }
        final boolean ok = sub.equals("give")
                ? cosmetics.grantTrim(target.getUniqueId(), args[2])
                : cosmetics.revokeTrim(target.getUniqueId(), args[2]);
        sender.sendMessage(ok
                ? c("&6[Trims] &f" + (sub.equals("give") ? "Given " : "Taken ") + "&b" + args[2].toLowerCase(Locale.ROOT) + " &f(" + args[1] + ").")
                : c("&cUnknown trim."));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
        if (cosmetics == null) return Collections.emptyList();
        final boolean admin = sender.hasPermission(ADMIN);
        final List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.add("remove");
            if (admin) options.addAll(List.of("give", "take"));
        } else if (admin && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take"))) {
            if (args.length == 2)
                options.addAll(plugin.getServer().getOnlinePlayers().stream().map(Player::getName).toList());
            else if (args.length == 3)
                options.addAll(cosmetics.trimNames());
        }
        final String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }

}
