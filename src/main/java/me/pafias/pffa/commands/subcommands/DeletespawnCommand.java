package me.pafias.pffa.commands.subcommands;

import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.services.SpawnManager;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

public class DeletespawnCommand extends BaseFFACommand {

    public DeletespawnCommand() {
        super("deletespawn", "ffa.deletespawn", "delspawn", "removespawn", "spawndelete");
    }

    @NotNull
    @Override
    public String getArgs() {
        return "<spawn>";
    }

    @NotNull
    @Override
    public String getDescription() {
        return "Delete a saved spawnpoint";
    }

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(CC.t("&c/" + mainCommand + " " + getName() + " " + getArgs()));
            return;
        }
        final String name = args[1];
        final SpawnManager spawnManager = plugin.getSM().getSpawnManager();
        if (!spawnManager.getSpawns().containsKey(name.toLowerCase())) {
            sender.sendMessage(CC.t("&cThat spawn does not exist!"));
            return;
        }
        if (!spawnManager.deleteSpawn(name)) {
            sender.sendMessage(CC.t("&cFailed to delete the spawn."));
            return;
        }
        // Refresh the GUIs players may have open
        if (plugin.getSM().getGuiManager() != null)
            plugin.getSM().getGuiManager().refreshSpawnMenus();
        sender.sendMessage(CC.t("&aSpawn &e" + name + " &adeleted (file and spawn_menu.yml entry removed)."));
        sender.sendMessage(CC.t("&7If you had an NPC or armorstand named after this spawn, remove it too."));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2)
            return plugin.getSM().getSpawnManager().getSpawns().keySet()
                    .stream()
                    .filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
        return Collections.emptyList();
    }

}
