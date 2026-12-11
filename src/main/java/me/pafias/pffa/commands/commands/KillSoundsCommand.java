package me.pafias.pffa.commands.commands;

import me.pafias.pffa.cosmetics.CosmeticsManager;
import me.pafias.pffa.killsounds.KillSoundManager;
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

/**
 * /killsounds (also /kill sounds)
 * menu | list | select &lt;id&gt; | random | remove | preview &lt;id&gt; | give|take &lt;player&gt; &lt;id&gt; | admin
 */
public class KillSoundsCommand implements CommandExecutor, TabExecutor {

    private static final String PREFIX = "&6[KillSounds] &f";
    private final pFFA plugin;

    public KillSoundsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final KillSoundManager manager = plugin.getSM().getKillSoundManager();
        if (manager == null) {
            sender.sendMessage(CC.t("&cKill sounds are unavailable right now."));
            return true;
        }
        final String arg = args.length == 0 ? "menu" : args[0].toLowerCase(Locale.ROOT);

        if (arg.equals("give") || arg.equals("take")) {
            if (!sender.hasPermission(KillSoundManager.ADMIN_PERMISSION)) {
                sender.sendMessage(CC.t("&cNo permission."));
                return true;
            }
            if (args.length < 3) {
                sender.sendMessage(CC.t("&cUsage: /killsounds " + arg + " <player> <id>"));
                sender.sendMessage(CC.t("&7Kill sounds: &f" + String.join(", ", manager.ids())));
                return true;
            }
            final OfflinePlayer target = CosmeticsManager.findPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(CC.t("&cPlayer not found (they must have joined before)."));
                return true;
            }
            final boolean ok = arg.equals("give") ? manager.grant(target.getUniqueId(), args[2]) : manager.revoke(target.getUniqueId(), args[2]);
            sender.sendMessage(CC.t(ok ? PREFIX + (arg.equals("give") ? "Given " : "Taken ") + args[2] + " (" + args[1] + ")." : "&cNo such kill sound."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        if (!player.hasPermission(KillSoundManager.PERMISSION)) {
            sender.sendMessage(CC.t("&cNo permission."));
            return true;
        }
        switch (arg) {
            case "menu" -> manager.openMenu(player);
            case "admin", "panel" -> {
                if (!player.hasPermission(KillSoundManager.ADMIN_PERMISSION)) {
                    player.sendMessage(CC.t("&cNo permission."));
                    return true;
                }
                manager.openAdmin(player, 0);
            }
            case "list" -> {
                final StringBuilder builder = new StringBuilder();
                for (KillSoundManager.KillSound sound : manager.all()) {
                    if (builder.length() > 0) builder.append("&f, ");
                    builder.append(manager.canUse(player, sound) ? "&a" : "&8").append(sound.id);
                }
                player.sendMessage(CC.t(PREFIX + "Available: " + builder));
                player.sendMessage(CC.t("&7Selected: " + manager.describe(player)));
            }
            case "random" -> reply(player, manager.select(player, KillSoundManager.RANDOM), PREFIX + "A &drandom &fkill sound plays on every kill.");
            case "remove", "off", "none", "reset" -> {
                manager.remove(player);
                player.sendMessage(CC.t(PREFIX + "Kill sound removed."));
            }
            case "preview", "test" -> {
                if (args.length < 2) {
                    player.sendMessage(CC.t("&cUsage: /killsounds preview <id>"));
                    return true;
                }
                final KillSoundManager.KillSound sound = manager.get(args[1]);
                if (sound == null) {
                    player.sendMessage(CC.t("&cNo such kill sound."));
                    return true;
                }
                final String error = manager.preview(player, sound);
                if (error != null) player.sendMessage(CC.t("&c" + error));
            }
            case "select", "set" -> {
                if (args.length < 2) {
                    player.sendMessage(CC.t("&cUsage: /killsounds select <id>"));
                    return true;
                }
                select(player, manager, args[1]);
            }
            default -> select(player, manager, args[0]);
        }
        return true;
    }

    private void select(Player player, KillSoundManager manager, String id) {
        final String error = manager.select(player, id);
        final KillSoundManager.KillSound sound = manager.get(id);
        reply(player, error, PREFIX + "Selected: " + (sound != null ? sound.name : "&dRandom"));
    }

    private static void reply(Player player, @Nullable String error, String success) {
        player.sendMessage(CC.t(error != null ? "&c" + error : success));
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final KillSoundManager manager = plugin.getSM().getKillSoundManager();
        if (manager == null) return List.of();
        final List<String> options = new ArrayList<>();
        final boolean admin = sender.hasPermission(KillSoundManager.ADMIN_PERMISSION);
        if (args.length == 1) {
            options.addAll(manager.ids());
            options.addAll(List.of("menu", "list", "select", "random", "preview", "remove"));
            if (admin) options.addAll(List.of("give", "take", "admin"));
        } else if (admin && (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take"))) {
            if (args.length == 2) plugin.getServer().getOnlinePlayers().forEach(p -> options.add(p.getName()));
            else if (args.length == 3) options.addAll(manager.ids());
        } else if (args.length == 2 && List.of("select", "preview", "set", "test").contains(args[0].toLowerCase(Locale.ROOT))) {
            options.addAll(manager.ids());
        }
        final String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
