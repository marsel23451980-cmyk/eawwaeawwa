package me.pafias.pffa.commands.subcommands;

import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.objects.User;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

public class KillCommand extends BaseFFACommand {

    public KillCommand() {
        super("kill", null, "suicide", "die");
        killCooldownMillis = plugin.getConfig().getLong("commands.kill_command_cooldown") * 1000L;
    }

    private final long killCooldownMillis;

    @NotNull
    @Override
    public String getArgs() {
        return "";
    }

    @NotNull
    @Override
    public String getDescription() {
        return "Kill yourself";
    }

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        if (args.length == 1) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(CC.t("&cOnly players."));
                return;
            }
            final User user = plugin.getSM().getUserManager().getUser(player);
            if (user.isInSpawn())
                return;
            if (System.currentTimeMillis() - user.lastKillMillis < killCooldownMillis) {
                sender.sendMessage(CC.t("&cPlease wait until using this command again"));
                return;
            }
            if (plugin.getSM().getCombatLogManager().isInCombat(user.getPlayer())) {
                sender.sendMessage(CC.t("&cYou cannot do this while in combat"));
                return;
            }
            user.lastKillMillis = System.currentTimeMillis();
            if (user.isInDuel()) {
                user.getPlayer().setHealth(0); // duels are handled by the DuelManager
                return;
            }
            // /kill, /die, ...: go to the spawn with nothing on you (no death, no drops, no death message)
            if (!user.sendToSpawnNaked())
                user.getPlayer().setHealth(0); // lobby not set: fall back to a normal death
        } else if (args.length > 1 && sender.hasPermission("ffa.kill.others")) {
            final Player target = plugin.getServer().getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(CC.t("&cPlayer not found."));
                return;
            }
            target.setHealth(0);
            sender.sendMessage(CC.t("&aKilled &b" + me.pafias.pffa.disguise.DisguiseManager.nameOf(target)));
        }
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length >= 3) return Collections.emptyList();
        if (args.length == 2 && sender.hasPermission("ffa.kill.others"))
            return plugin.getServer().getOnlinePlayers()
                    .stream()
                    .filter(p -> ((Player) sender).canSee(p))
                    .map(Player::getName)
                    .filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase()))
                    .collect(Collectors.toList());
        else
            return Collections.emptyList();
    }

}
