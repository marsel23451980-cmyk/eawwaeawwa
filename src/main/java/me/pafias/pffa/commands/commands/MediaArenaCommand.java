package me.pafias.pffa.commands.commands;

import me.pafias.pffa.media.MediaArenaManager;
import me.pafias.pffa.pFFA;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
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
 * /ma                 - go to the media arena (ffa.ma)
 * /ma invite &lt;player&gt;  - invite a player to the media arena (ffa.ma)
 * /ma accept | deny   - answer an invite (everybody)
 * /ma leave           - go back to the lobby
 * /ma setspawn        - set the arena spawn (ffa.ma.admin)
 */
public class MediaArenaCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;
    private final String cmd;       // "ma" / "ca"
    private final String title;     // "Media arena" / "Donator arena"
    private final String perm;      // "ffa.ma" / "ffa.ca"
    private final String admin;     // "ffa.ma.admin" / "ffa.ca.admin"
    private final String prefix;    // "&6[MediaArena] &f"
    private final java.util.function.Supplier<MediaArenaManager> managerSupplier;

    /** /ma - media arena */
    public MediaArenaCommand(pFFA plugin) {
        this(plugin, "ma", "Media arena", "ffa.ma", "&6[MediaArena] &f",
                () -> plugin.getSM().getMediaArenaManager());
    }

    /**
     * Generic arena command (used for /ma and /ca).
     */
    public MediaArenaCommand(pFFA plugin, String cmd, String title, String perm, String prefix,
                             java.util.function.Supplier<MediaArenaManager> managerSupplier) {
        this.plugin = plugin;
        this.cmd = cmd;
        this.title = title;
        this.perm = perm;
        this.admin = perm + ".admin";
        this.prefix = prefix;
        this.managerSupplier = managerSupplier;
    }

    private static String c(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    private static void err(CommandSender sender, String text) {
        sender.sendMessage(c("&c" + text));
    }

    private void help(CommandSender sender) {
        sender.sendMessage(c("&f---------------- &b" + title + " &f----------------"));
        if (sender.hasPermission(perm)) {
            sender.sendMessage(c("&3/" + cmd + " &9- Go to the " + title.toLowerCase(Locale.ROOT)));
            sender.sendMessage(c("&3/" + cmd + " invite <player> &9- Invite a player to the " + title.toLowerCase(Locale.ROOT)));
        }
        sender.sendMessage(c("&3/" + cmd + " accept &9/ &3deny &9- Answer an invite"));
        sender.sendMessage(c("&3/" + cmd + " leave &9- Go back to the lobby"));
        if (sender.hasPermission(admin))
            sender.sendMessage(c("&3/" + cmd + " setspawn &9- Set the arena spawn to your position"));
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players.");
            return true;
        }
        final MediaArenaManager manager = managerSupplier.get();
        if (manager == null) {
            err(sender, "The " + title.toLowerCase(Locale.ROOT) + " is not available right now.");
            return true;
        }

        if (args.length == 0) {
            if (!player.hasPermission(perm)) {
                err(sender, "You don't have permission to use the " + title.toLowerCase(Locale.ROOT) + ".");
                return true;
            }
            final String error = manager.teleport(player);
            if (error != null) err(sender, error);
            else player.sendMessage(c(prefix + "Teleported to the " + title.toLowerCase(Locale.ROOT) + "."));
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "invite" -> invite(player, manager, args);
            case "accept" -> {
                final MediaArenaManager.Invite invite = manager.getInvite(player.getUniqueId());
                if (invite == null) {
                    err(sender, "You have no pending " + title.toLowerCase(Locale.ROOT) + " invite.");
                    return true;
                }
                final String error = manager.teleport(player);
                if (error != null) {
                    err(sender, error);
                    return true;
                }
                manager.removeInvite(player.getUniqueId());
                player.sendMessage(c(prefix + "Teleported to the " + title.toLowerCase(Locale.ROOT) + "."));
                final Player inviter = Bukkit.getPlayer(invite.inviter());
                if (inviter != null)
                    inviter.sendMessage(c(prefix + "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &faccepted your invite."));
            }
            case "deny", "decline" -> {
                final MediaArenaManager.Invite invite = manager.getInvite(player.getUniqueId());
                if (invite == null) {
                    err(sender, "You have no pending " + title.toLowerCase(Locale.ROOT) + " invite.");
                    return true;
                }
                manager.removeInvite(player.getUniqueId());
                player.sendMessage(c(prefix + "Invite declined."));
                final Player inviter = Bukkit.getPlayer(invite.inviter());
                if (inviter != null)
                    inviter.sendMessage(c(prefix + "&c" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &fdeclined your invite."));
            }
            case "leave", "lobby" -> {
                if (plugin.getLobbySpawn() == null) {
                    err(sender, "The lobby is not set up.");
                    return true;
                }
                final me.pafias.pffa.objects.User user = plugin.getSM().getUserManager().getUser(player);
                if (user != null && user.isInDuel()) {
                    err(sender, "You cannot do this during a duel.");
                    return true;
                }
                // back to the lobby with nothing on you, full health
                if (user == null || !user.sendToSpawnNaked())
                    player.teleport(plugin.getLobbySpawn());
                player.sendMessage(c(prefix + "Back in the lobby."));
            }
            case "setspawn" -> {
                if (!player.hasPermission(admin)) {
                    help(sender);
                    return true;
                }
                manager.setSpawn(player.getLocation());
                player.sendMessage(c(prefix + "" + title + " spawn set to your position."));
            }
            default -> help(sender);
        }
        return true;
    }

    private void invite(Player player, MediaArenaManager manager, String[] args) {
        if (!player.hasPermission(perm)) {
            err(player, "You don't have permission to invite players to the " + title.toLowerCase(Locale.ROOT) + ".");
            return;
        }
        if (args.length < 2) {
            err(player, "Usage: /" + cmd + " invite <player>");
            return;
        }
        if (manager.getSpawn() == null) {
            err(player, "The " + title.toLowerCase(Locale.ROOT) + " has not been set up yet.");
            return;
        }
        final Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            err(player, "That player is not online.");
            return;
        }
        if (target.equals(player)) {
            err(player, "You cannot invite yourself.");
            return;
        }
        manager.addInvite(target.getUniqueId(), player.getUniqueId());
        player.sendMessage(c(prefix + "Invited &b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(target) + " &fto the " + title.toLowerCase(Locale.ROOT) + "."));

        final LegacyComponentSerializer legacy = LegacyComponentSerializer.legacySection();
        target.sendMessage(legacy.deserialize(c(prefix + "&b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(player) + " &finvited you to the " + title.toLowerCase(Locale.ROOT) + ". "))
                .append(legacy.deserialize(c("&a&l[ACCEPT]")).clickEvent(ClickEvent.runCommand("/" + cmd + " accept")))
                .append(Component.text(" "))
                .append(legacy.deserialize(c("&c&l[DENY]")).clickEvent(ClickEvent.runCommand("/" + cmd + " deny"))));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            final List<String> subs = new ArrayList<>(List.of("accept", "deny", "leave"));
            if (sender.hasPermission(perm)) subs.add("invite");
            if (sender.hasPermission(admin)) subs.add("setspawn");
            final String lower = args[0].toLowerCase(Locale.ROOT);
            return subs.stream().filter(s -> s.startsWith(lower)).toList();
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("invite") && sender.hasPermission(perm)) {
            final String lower = args[1].toLowerCase(Locale.ROOT);
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(s -> s.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
        }
        return Collections.emptyList();
    }

}
