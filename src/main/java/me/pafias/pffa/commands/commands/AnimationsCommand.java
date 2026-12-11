package me.pafias.pffa.commands.commands;

import me.pafias.pffa.animations.AnimationManager;
import me.pafias.pffa.animations.KillAnimation;
import me.pafias.pffa.cosmetics.CosmeticsManager;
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
 * /animations                   - menu (LMB select, RMB preview)
 * /animations list              - list of animations
 * /animations select &lt;id&gt;     - pick an animation (or just /animations &lt;id&gt;)
 * /animations random            - a random animation on every kill
 * /animations preview &lt;id&gt;    - play it in front of you
 * /animations remove            - remove your animation (nothing is played)
 * /animations stop              - stop your running animation
 * /animations give|take &lt;player&gt; &lt;id&gt; - give or take one animation (ffa.animations.admin)
 * /animations stopall           - stop every running animation (ffa.animations.admin)
 * /animations delete &lt;id&gt;     - delete an animation FOR GOOD, for everybody; must be confirmed with
 *                                 /animations delete &lt;id&gt; confirm (ffa.animations.admin). Can not be undone.
 */
public class AnimationsCommand implements CommandExecutor, TabExecutor {

    private static final String PREFIX = "&6[Animations] &f";

    private final pFFA plugin;

    public AnimationsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void help(CommandSender sender) {
        sender.sendMessage(c("&f------------------ &bKill animations &f------------------"));
        sender.sendMessage(c("&3/animations &9- Animation menu"));
        sender.sendMessage(c("&3/animations list &9- List of animations"));
        sender.sendMessage(c("&3/animations select <id> &9- Select an animation"));
        sender.sendMessage(c("&3/animations random &9- Random animation"));
        sender.sendMessage(c("&3/animations preview <id> &9- Preview"));
        sender.sendMessage(c("&3/animations remove &9- Remove your animation"));
        sender.sendMessage(c("&3/animations stop &9- Stop your running animation"));
        if (sender.hasPermission("ffa.animations.admin")) {
            sender.sendMessage(c("&3/animations give|take <player> <id> &9- Give or take an animation"));
            sender.sendMessage(c("&3/animations stopall &9- Stop every running animation on the server"));
            sender.sendMessage(c("&3/animations delete <id> &9- Delete an animation FOR GOOD (asks to confirm; or Shift+right-click in the menu)"));
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final AnimationManager manager = plugin.getSM().getAnimationManager();
        if (manager == null || !manager.isEnabled()) {
            sender.sendMessage(ChatColor.RED + "Animations are unavailable right now.");
            return true;
        }
        final String arg = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);

        if (arg.equals("stopall")) {
            if (!sender.hasPermission("ffa.animations.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            sender.sendMessage(c(PREFIX + "Stopped animations: &b" + manager.stopAll()));
            return true;
        }
        if (arg.equals("give") || arg.equals("take")) {
            if (!sender.hasPermission("ffa.animations.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage(c("&cUsage: /animations " + arg + " <player> <id>"));
                sender.sendMessage(c("&7Animations: &f" + String.join(", ", manager.ids())));
                return true;
            }
            final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(c("&cPlayer not found (they must have joined before)."));
                return true;
            }
            final boolean ok = arg.equals("give")
                    ? manager.grant(target.getUniqueId(), args[2])
                    : manager.revoke(target.getUniqueId(), args[2]);
            sender.sendMessage(ok ? c(PREFIX + (arg.equals("give") ? "Given " : "Taken ") + manager.get(args[2]).displayName()
                    + " &f(" + args[1] + ").") : c("&cNo such animation."));
            return true;
        }
        if (arg.equals("delete")) {
            if (!sender.hasPermission("ffa.animations.admin")) {
                sender.sendMessage(ChatColor.RED + "No permission.");
                return true;
            }
            if (args.length < 2) {
                sender.sendMessage(c("&cUsage: /animations delete <id>"));
                return true;
            }
            final String key = sender.getName();
            if (args.length >= 3 && args[2].equalsIgnoreCase("confirm")) {
                final KillAnimation deleted = manager.confirmPurge(key, args[1]);
                if (deleted == null) {
                    sender.sendMessage(c("&cNothing was deleted. Start again with /animations delete " + args[1]
                            + " (the confirmation is valid for 20 seconds)."));
                } else {
                    sender.sendMessage(c(PREFIX + "Animation deleted for good: " + deleted.displayName()));
                    plugin.getLogger().info("[Animations] " + sender.getName() + " deleted the animation '" + deleted.id() + "' for good.");
                }
                return true;
            }
            final KillAnimation animation = manager.requestPurge(key, args[1]);
            if (animation == null) {
                sender.sendMessage(c("&cNo such animation."));
                return true;
            }
            sender.sendMessage(c(PREFIX + "Delete " + animation.displayName() + " &ffor good? &cThis can NOT be undone."));
            sender.sendMessage(c("&7It disappears from the plugin, from all players and from the config."));
            sender.sendMessage(c("&eTo confirm (20 seconds): &f/animations delete " + animation.id() + " confirm"));
            return true;
        }
        if (arg.equals("help") || arg.equals("?")) {
            help(sender);
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Players only.");
            return true;
        }
        if (!player.hasPermission("ffa.animations")) {
            sender.sendMessage(ChatColor.RED + "No permission.");
            return true;
        }

        switch (arg) {
            case "menu" -> manager.openMenu(player);
            case "list" -> {
                final StringBuilder builder = new StringBuilder();
                for (KillAnimation animation : manager.available()) {
                    if (builder.length() > 0) builder.append("&f, ");
                    builder.append(manager.canUse(player, animation) ? "&a" : "&8").append(animation.id());
                }
                player.sendMessage(c(PREFIX + "Available: " + builder));
                player.sendMessage(c("&7Currently selected: " + manager.describe(player)));
            }
            case "random" -> reply(player, manager.select(player, AnimationManager.RANDOM),
                    PREFIX + "A &drandom &fanimation now plays on every kill.");
            case "remove", "off", "none", "reset", "clear", "disable" -> {
                manager.remove(player);
                player.sendMessage(c(PREFIX + "Animation removed."));
            }
            case "stop" -> {
                manager.stop(player);
                player.sendMessage(c(PREFIX + "Your running animation was stopped."));
            }
            case "preview", "test", "try" -> {
                if (args.length < 2) {
                    player.sendMessage(c("&cUsage: /animations preview <id>"));
                    return true;
                }
                final KillAnimation animation = manager.get(args[1]);
                if (animation == null) {
                    player.sendMessage(c("&cNo such animation."));
                    return true;
                }
                reply(player, manager.preview(player, animation), PREFIX + "Preview: " + animation.displayName());
            }
            case "select", "set", "choose" -> {
                if (args.length < 2) {
                    player.sendMessage(c("&cUsage: /animations select <id>"));
                    return true;
                }
                select(player, manager, args[1]);
            }
            default -> select(player, manager, args[0]);
        }
        return true;
    }

    private void select(Player player, AnimationManager manager, String id) {
        final String error = manager.select(player, id);
        final KillAnimation animation = manager.get(id);
        reply(player, error, PREFIX + "Selected animation: " + (animation != null ? animation.displayName() : "&dRandom"));
    }

    private static void reply(Player player, @Nullable String error, String success) {
        player.sendMessage(c(error != null ? "&c" + error : success));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final AnimationManager manager = plugin.getSM().getAnimationManager();
        if (manager == null) return Collections.emptyList();
        final List<String> options = new ArrayList<>();
        if (args.length == 1) {
            options.addAll(manager.ids());
            options.addAll(List.of("menu", "list", "select", "random", "preview", "remove", "stop"));
            if (sender.hasPermission("ffa.animations.admin")) options.addAll(List.of("give", "take", "stopall", "delete"));
        } else if (sender.hasPermission("ffa.animations.admin")
                && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take"))) {
            if (args.length == 2) {
                final String prefix = args[1].toLowerCase(Locale.ROOT);
                return plugin.getServer().getOnlinePlayers().stream().map(Player::getName)
                        .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
            }
            if (args.length == 3) options.addAll(manager.ids());
        } else if (args.length == 2 && List.of("select", "preview", "set", "test").contains(args[0].toLowerCase(Locale.ROOT))) {
            options.addAll(manager.ids());
        } else if (args.length == 2 && sender.hasPermission("ffa.animations.admin")) {
            if (args[0].equalsIgnoreCase("delete")) options.addAll(manager.ids());
        } else if (args.length == 3 && sender.hasPermission("ffa.animations.admin") && args[0].equalsIgnoreCase("delete")) {
            options.add("confirm");
        }
        final String lower = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.startsWith(lower)).toList();
    }

}
