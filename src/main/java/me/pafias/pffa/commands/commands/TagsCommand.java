package me.pafias.pffa.commands.commands;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.cosmetics.CosmeticsManager.Tag;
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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Player: /tags, /tags set &lt;id&gt;, /tags none, /tags list
 * Admin (ffa.tags.admin): /tags create|delete|setdisplay|setperm|setdesc|give|take
 */
public class TagsCommand implements CommandExecutor, TabExecutor {

    private static final String ADMIN = "ffa.tags.admin";

    private final pFFA plugin;

    public TagsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private void help(CommandSender sender) {
        sender.sendMessage(c("&f-------------------- &bTags &f--------------------"));
        sender.sendMessage(c("&3/tags &9- Open the tag menu"));
        sender.sendMessage(c("&3/tags set <id> &9- Equip a tag"));
        sender.sendMessage(c("&3/tags none &9- Remove your tag"));
        sender.sendMessage(c("&3/tags list &9- List tags"));
        if (sender.hasPermission(ADMIN)) {
            sender.sendMessage(c("&3/tags create <id> <display> &9- Create a tag (use & colour codes)"));
            sender.sendMessage(c("&3/tags delete <id> &9- Delete a tag"));
            sender.sendMessage(c("&3/tags setdisplay <id> <display> &9- Change the text"));
            sender.sendMessage(c("&3/tags setdesc <id> <text> &9- Change the menu description"));
            sender.sendMessage(c("&3/tags setperm <id> <permission|none> &9- Require a permission"));
            sender.sendMessage(c("&3/tags give|take <player> <id> &9- Grant or take a tag"));
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
        if (cosmetics == null) {
            sender.sendMessage(ChatColor.RED + "Cosmetics are not available right now.");
            return true;
        }
        if (args.length == 0) {
            if (sender instanceof Player player)
                cosmetics.openTagMenu(player);
            else
                help(sender);
            return true;
        }

        final String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "menu" -> {
                if (sender instanceof Player player) cosmetics.openTagMenu(player);
                else sender.sendMessage(ChatColor.RED + "Only players.");
            }
            case "help" -> help(sender);
            case "list" -> {
                final List<Tag> list = cosmetics.getTags();
                if (list.isEmpty()) {
                    sender.sendMessage(c("&cThere are no tags yet."));
                    return true;
                }
                sender.sendMessage(c("&6Tags:"));
                for (Tag tag : list) {
                    final boolean usable = !(sender instanceof Player p) || cosmetics.canUse(p, tag);
                    sender.sendMessage(c((usable ? "&a" : "&c") + tag.id() + " &7- &r" + tag.display()));
                }
            }
            case "set", "equip" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Only players.");
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(c("&c/tags set <id>"));
                    return true;
                }
                if (cosmetics.equip(player, args[1]))
                    sender.sendMessage(c("&6[Tags] &fEquipped " + cosmetics.getEquippedTagDisplay(player) + "&f."));
                else
                    sender.sendMessage(c("&cUnknown tag, or you don't have it."));
            }
            case "none", "remove", "clear" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(ChatColor.RED + "Only players.");
                    return true;
                }
                cosmetics.unequip(player);
                sender.sendMessage(c("&6[Tags] &fTag removed."));
            }
            default -> admin(sender, cosmetics, sub, args);
        }
        return true;
    }

    private void admin(CommandSender sender, CosmeticsManager cosmetics, String sub, String[] args) {
        if (!sender.hasPermission(ADMIN)) {
            help(sender);
            return;
        }
        switch (sub) {
            case "create" -> {
                if (args.length < 3) {
                    sender.sendMessage(c("&c/tags create <id> <display>"));
                    return;
                }
                if (!CosmeticsManager.isValidId(args[1])) {
                    sender.sendMessage(c("&cThe id may only contain letters, numbers, '_' and '-' (max 32)."));
                    return;
                }
                final String display = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                if (cosmetics.createTag(args[1], display))
                    sender.sendMessage(c("&aCreated tag &b" + args[1].toLowerCase(Locale.ROOT) + "&a: &r" + display));
                else
                    sender.sendMessage(c("&cA tag with this id already exists."));
            }
            case "delete" -> {
                if (args.length < 2) {
                    sender.sendMessage(c("&c/tags delete <id>"));
                    return;
                }
                sender.sendMessage(cosmetics.deleteTag(args[1]) ? c("&aTag deleted.") : c("&cUnknown tag."));
            }
            case "setdisplay" -> {
                if (args.length < 3) {
                    sender.sendMessage(c("&c/tags setdisplay <id> <display>"));
                    return;
                }
                final String display = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                sender.sendMessage(cosmetics.setDisplay(args[1], display) ? c("&aTag updated: &r" + display) : c("&cUnknown tag."));
            }
            case "setdesc" -> {
                if (args.length < 3) {
                    sender.sendMessage(c("&c/tags setdesc <id> <text>"));
                    return;
                }
                final String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                sender.sendMessage(cosmetics.setDescription(args[1], text) ? c("&aDescription updated.") : c("&cUnknown tag."));
            }
            case "setperm" -> {
                if (args.length < 3) {
                    sender.sendMessage(c("&c/tags setperm <id> <permission|none>"));
                    return;
                }
                final String perm = args[2].equalsIgnoreCase("none") ? "" : args[2];
                sender.sendMessage(cosmetics.setPermission(args[1], perm) ? c("&aPermission updated.") : c("&cUnknown tag."));
            }
            case "give", "take" -> {
                if (args.length < 3) {
                    sender.sendMessage(c("&c/tags " + sub + " <player> <id>"));
                    return;
                }
                final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(c("&cPlayer not found (they must have joined before)."));
                    return;
                }
                final boolean ok = sub.equals("give")
                        ? cosmetics.grant(target.getUniqueId(), args[2])
                        : cosmetics.revoke(target.getUniqueId(), args[2]);
                sender.sendMessage(ok ? c("&aDone.") : c("&cUnknown tag."));
            }
            default -> help(sender);
        }
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final CosmeticsManager cosmetics = plugin.getSM().getCosmeticsManager();
        if (cosmetics == null) return Collections.emptyList();
        final boolean admin = sender.hasPermission(ADMIN);
        if (args.length == 1) {
            final List<String> subs = new ArrayList<>(List.of("menu", "set", "none", "list"));
            if (admin) subs.addAll(List.of("create", "delete", "setdisplay", "setdesc", "setperm", "give", "take"));
            return filter(subs, args[0]);
        }
        final String sub = args[0].toLowerCase(Locale.ROOT);
        final List<String> ids = cosmetics.getTags().stream().map(Tag::id).toList();
        if (args.length == 2) {
            if (sub.equals("set") || sub.equals("equip")) return filter(ids, args[1]);
            if (admin && List.of("delete", "setdisplay", "setdesc", "setperm").contains(sub)) return filter(ids, args[1]);
            if (admin && (sub.equals("give") || sub.equals("take")))
                return filter(plugin.getServer().getOnlinePlayers().stream().map(Player::getName).toList(), args[1]);
        }
        if (args.length == 3 && admin && (sub.equals("give") || sub.equals("take")))
            return filter(ids, args[2]);
        return Collections.emptyList();
    }

    private static List<String> filter(List<String> list, String prefix) {
        final String lower = prefix.toLowerCase(Locale.ROOT);
        return list.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

}
