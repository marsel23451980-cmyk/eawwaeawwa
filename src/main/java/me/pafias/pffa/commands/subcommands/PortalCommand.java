package me.pafias.pffa.commands.subcommands;

import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.portals.PortalManager;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

public class PortalCommand extends BaseFFACommand {

    public PortalCommand() {
        super("portal", "ffa.portal");
    }

    @Override
    public String getArgs() {
        return "<set|remove|list|tp>";
    }

    @Override
    public String getDescription() {
        return "Manage NPC portals (teleport to another world)";
    }

    private void help(CommandSender sender, String label) {
        sender.sendMessage(CC.t("&f------------------ &bFFA Portals &f------------------"));
        sender.sendMessage(CC.tf("&3/%s portal set <name> [permission] &9- Destination = your location", label));
        sender.sendMessage(CC.tf("&3/%s portal remove <name> &9- Delete a portal", label));
        sender.sendMessage(CC.tf("&3/%s portal list &9- All portals", label));
        sender.sendMessage(CC.tf("&3/%s portal tp <name> &9- Test: go to the destination", label));
        sender.sendMessage(CC.t("&7An NPC named like the portal (&f/ffa npc create <name> \"<nametag>\" <skin>&7) teleports whoever clicks it."));
    }

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        final PortalManager portals = plugin.getSM().getPortalManager();
        if (portals == null) {
            sender.sendMessage(CC.t("&cThe portal manager is not available (see the console)."));
            return;
        }
        if (args.length < 2) {
            help(sender, mainCommand);
            return;
        }
        switch (args[1].toLowerCase()) {
            case "set" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(CC.t("&cOnly players."));
                    return;
                }
                if (args.length < 3) {
                    help(sender, mainCommand);
                    return;
                }
                try {
                    portals.set(args[2], player.getLocation(), args.length > 3 ? args[3] : "");
                } catch (IllegalArgumentException ex) {
                    sender.sendMessage(CC.t("&c" + ex.getMessage()));
                    return;
                }
                sender.sendMessage(CC.t("&aPortal &f" + args[2] + " &asaved: destination is your location in world &f" + player.getWorld().getName() + "&a."));
                sender.sendMessage(CC.t("&7Now stand where the NPC should be and run &f/" + mainCommand + " npc create " + args[2] + " \"<nametag>\" <skin>"));
            }
            case "remove", "delete" -> {
                if (args.length < 3) {
                    help(sender, mainCommand);
                    return;
                }
                if (portals.remove(args[2]))
                    sender.sendMessage(CC.t("&aPortal &f" + args[2] + " &aremoved. (The NPC stays: remove it with &f/" + mainCommand + " npc remove&a.)"));
                else
                    sender.sendMessage(CC.t("&cNo portal named '" + args[2] + "'."));
            }
            case "list" -> {
                if (portals.getPortals().isEmpty()) {
                    sender.sendMessage(CC.t("&bPortals: &f-"));
                    return;
                }
                sender.sendMessage(CC.t("&bPortals (" + portals.getPortals().size() + "):"));
                for (final PortalManager.Portal p : portals.getPortals()) {
                    final boolean loaded = p.toLocation() != null;
                    sender.sendMessage(CC.t("&3" + p.getName() + " &7-> &f" + p.describe() + (loaded ? "" : " &c(world not loaded)")
                            + (p.getPermission().isEmpty() ? "" : " &7perm: &f" + p.getPermission())));
                }
            }
            case "tp" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(CC.t("&cOnly players."));
                    return;
                }
                if (args.length < 3) {
                    help(sender, mainCommand);
                    return;
                }
                if (!portals.adminTeleport(player, args[2]))
                    sender.sendMessage(CC.t("&cUnknown portal or its world is not loaded."));
            }
            default -> help(sender, mainCommand);
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2)
            return Stream.of("set", "remove", "list", "tp")
                    .filter(s -> s.startsWith(args[1].toLowerCase()))
                    .toList();
        final PortalManager portals = plugin.getSM().getPortalManager();
        if (args.length == 3 && portals != null && !args[1].equalsIgnoreCase("list"))
            return portals.names().stream()
                    .filter(n -> n.toLowerCase().startsWith(args[2].toLowerCase()))
                    .toList();
        return Collections.emptyList();
    }

}
