package me.pafias.pffa.commands.commands;

import me.pafias.pffa.chatcolor.ChatColorManager;
import me.pafias.pffa.pFFA;
import org.bukkit.ChatColor;
import org.bukkit.OfflinePlayer;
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
 * /chatcolor                 - open the menu
 * /chatcolor &lt;color&gt;        - pick one of the 16 colours (name or code)
 * /chatcolor #RRGGBB         - custom hex colour (ffa.chatcolor.hex)
 * /chatcolor bold|italic     - toggle a format (ffa.chatcolor.format)
 * /chatcolor reset           - back to the default
 * /chatcolor give|take &lt;player&gt; &lt;color|hex|format&gt; - give or take a colour (ffa.chatcolor.admin)
 */
public class ChatColorCommand implements CommandExecutor, TabExecutor {

    private static final String PREFIX = "&6[ChatColor] &f";
    private static final String ADMIN = "ffa.chatcolor.admin";

    private final pFFA plugin;

    public ChatColorCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void help(CommandSender sender) {
        sender.sendMessage(c("&f------------------ &bChat colour &f------------------"));
        sender.sendMessage(c("&3/chatcolor &9- Open the colour menu"));
        sender.sendMessage(c("&3/chatcolor <color> &9- Pick a colour (e.g. aqua, gold, red)"));
        sender.sendMessage(c("&3/chatcolor #RRGGBB &9- Custom hex colour"));
        sender.sendMessage(c("&3/chatcolor bold &9/ &3italic &9- Toggle a format"));
        sender.sendMessage(c("&3/chatcolor reset &9- Back to the default colour"));
        sender.sendMessage(c("&3/chatcolor list &9- List the colours"));
        if (sender.hasPermission(ADMIN))
            sender.sendMessage(c("&3/chatcolor give|take <player> <color|hex|format> &9- Give or take a colour"));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        if (sub.equals("give") || sub.equals("take")) {
            admin(sender, sub, args);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players. Console: /chatcolor give|take <player> <color|hex|format>");
            return true;
        }
        final ChatColorManager manager = plugin.getSM().getChatColorManager();
        if (manager == null || !plugin.getConfig().getBoolean("chatcolor.enabled", true)) {
            sender.sendMessage(ChatColor.RED + "Chat colours are not available right now.");
            return true;
        }
        if (args.length == 0) {
            manager.openMenu(player);
            return true;
        }

        final String arg = args[0].toLowerCase(Locale.ROOT);
        switch (arg) {
            case "help", "?" -> help(sender);
            case "menu" -> manager.openMenu(player);
            case "reset", "off", "clear", "none", "default", "remove" -> {
                manager.reset(player);
                player.sendMessage(c(PREFIX + "Chat colour reset."));
            }
            case "bold", "b" -> {
                final String error = manager.toggleBold(player);
                if (error != null) player.sendMessage(c("&c" + error));
                else player.sendMessage(c(PREFIX + "Bold is now " + (manager.isBold(player) ? "&aON" : "&cOFF") + "&f."));
            }
            case "italic", "i" -> {
                final String error = manager.toggleItalic(player);
                if (error != null) player.sendMessage(c("&c" + error));
                else player.sendMessage(c(PREFIX + "Italic is now " + (manager.isItalic(player) ? "&aON" : "&cOFF") + "&f."));
            }
            case "list", "colors", "colours" -> {
                final StringBuilder builder = new StringBuilder();
                for (ChatColorManager.ColorEntry entry : ChatColorManager.COLORS) {
                    if (builder.length() > 0) builder.append("&f, ");
                    builder.append(manager.canUseColor(player, entry) ? "&" + entry.code() : "&8").append(entry.name());
                }
                player.sendMessage(c(PREFIX + "Colours: " + builder));
                player.sendMessage(c("&7Hex colours: &f/chatcolor #RRGGBB" + (manager.canUseHex(player) ? "" : " &c(no permission)")));
            }
            default -> {
                final String error = manager.setColor(player, args[0]);
                if (error != null) {
                    player.sendMessage(c("&c" + error));
                } else {
                    player.sendMessage(c(PREFIX + "Chat colour set: ") + manager.getPrefix(player) + manager.describe(player));
                }
            }
        }
        return true;
    }

    private void admin(CommandSender sender, String sub, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return;
        }
        final ChatColorManager manager = plugin.getSM().getChatColorManager();
        if (manager == null) {
            sender.sendMessage(ChatColor.RED + "Chat colours are not available right now.");
            return;
        }
        if (args.length < 3) {
            sender.sendMessage(c("&c/chatcolor " + sub + " <player> <color|hex|format>"));
            sender.sendMessage(c("&7Values: &f" + String.join(", ", manager.giveNames())));
            return;
        }
        final OfflinePlayer target = me.pafias.pffa.cosmetics.CosmeticsManager.findPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(c("&cPlayer not found (they must have joined before)."));
            return;
        }
        final boolean ok = sub.equals("give")
                ? manager.grant(target.getUniqueId(), args[2])
                : manager.revoke(target.getUniqueId(), args[2]);
        sender.sendMessage(ok
                ? c(PREFIX + (sub.equals("give") ? "Given " : "Taken ") + "&b" + args[2].toLowerCase(Locale.ROOT) + " &f(" + args[1] + ").")
                : c("&cUnknown colour. Use a colour name, hex or format."));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final ChatColorManager manager = plugin.getSM().getChatColorManager();
        if (manager == null) return Collections.emptyList();
        final boolean admin = sender.hasPermission(ADMIN);
        final List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(manager.colorNames());
            options.addAll(List.of("bold", "italic", "reset", "list", "menu"));
            if (admin) options.addAll(List.of("give", "take"));
        } else if (admin && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take"))) {
            if (args.length == 2)
                options.addAll(plugin.getServer().getOnlinePlayers().stream().map(Player::getName).toList());
            else if (args.length == 3)
                options.addAll(manager.giveNames());
        }
        final String lower = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

}
