package me.pafias.pffa.commands.commands;

import me.pafias.pffa.boards.BoardManager;
import me.pafias.pffa.pFFA;
import me.pafias.putils.CC;
import org.bukkit.Location;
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

/** /boards: admin | create &lt;id&gt; &lt;type&gt; | delete &lt;id&gt; | move &lt;id&gt; | tp &lt;id&gt; | list */
public class BoardsCommand implements CommandExecutor, TabExecutor {

    private final pFFA plugin;

    public BoardsCommand(pFFA plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        final BoardManager manager = plugin.getSM().getBoardManager();
        if (manager == null) {
            sender.sendMessage(CC.t("&cLeaderboard holograms are unavailable right now."));
            return true;
        }
        if (!sender.hasPermission(BoardManager.ADMIN_PERMISSION)) {
            sender.sendMessage(CC.t("&cNo permission."));
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cPlayers only."));
            return true;
        }
        final String arg = args.length == 0 ? "admin" : args[0].toLowerCase(Locale.ROOT);
        switch (arg) {
            case "list" -> {
                for (BoardManager.Board board : manager.all())
                    player.sendMessage(CC.t("&e" + board.id + " &7- " + board.type.title() + " (" + board.world + " " + (int) board.x + " " + (int) board.y + " " + (int) board.z + ")"));
                if (manager.all().isEmpty()) player.sendMessage(CC.t("&7No boards yet. /boards create <id> <type>"));
            }
            case "create" -> {
                if (args.length < 3) {
                    player.sendMessage(CC.t("&cUsage: /boards create <id> <" + String.join("|", types()) + ">"));
                    return true;
                }
                final BoardManager.Type type;
                try {
                    type = BoardManager.Type.valueOf(args[2].toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ex) {
                    player.sendMessage(CC.t("&cTypes: " + String.join(", ", types())));
                    return true;
                }
                final Location at = player.getLocation();
                player.sendMessage(CC.t(manager.create(args[1], type, at) != null ? "&aBoard created where you stand." : "&cInvalid id or it exists already."));
            }
            case "delete", "remove" -> {
                final BoardManager.Board board = args.length < 2 ? null : manager.get(args[1]);
                if (board == null) player.sendMessage(CC.t("&cNo such board."));
                else {
                    manager.delete(board);
                    player.sendMessage(CC.t("&aDeleted."));
                }
            }
            case "move" -> {
                final BoardManager.Board board = args.length < 2 ? null : manager.get(args[1]);
                if (board == null) player.sendMessage(CC.t("&cNo such board."));
                else {
                    manager.place(board, player.getLocation());
                    player.sendMessage(CC.t("&aMoved."));
                }
            }
            case "tp" -> {
                final BoardManager.Board board = args.length < 2 ? null : manager.get(args[1]);
                final Location at = board == null ? null : manager.locationOf(board);
                if (at == null) player.sendMessage(CC.t("&cNo such board."));
                else player.teleport(at);
            }
            default -> manager.openAdmin(player, 0);
        }
        return true;
    }

    private static List<String> types() {
        final List<String> list = new ArrayList<>();
        for (BoardManager.Type type : BoardManager.Type.values()) list.add(type.name().toLowerCase(Locale.ROOT));
        return list;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        final BoardManager manager = plugin.getSM().getBoardManager();
        if (manager == null || !sender.hasPermission(BoardManager.ADMIN_PERMISSION)) return List.of();
        final List<String> options = new ArrayList<>();
        if (args.length == 1) options.addAll(List.of("admin", "create", "delete", "move", "tp", "list"));
        else if (args.length == 2 && !args[0].equalsIgnoreCase("create")) manager.all().forEach(b -> options.add(b.id));
        else if (args.length == 3 && args[0].equalsIgnoreCase("create")) options.addAll(types());
        final String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        return options.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(last)).toList();
    }
}
