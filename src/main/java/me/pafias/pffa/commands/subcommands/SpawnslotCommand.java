package me.pafias.pffa.commands.subcommands;

import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.services.SpawnManager;
import me.pafias.putils.CC;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.List;

public class SpawnslotCommand extends BaseFFACommand {

    public SpawnslotCommand() {
        super("spawnslot", "ffa.savespawn", "setslot");
    }

    @NotNull
    @Override
    public String getArgs() {
        return "<spawn> <slot>";
    }

    @NotNull
    @Override
    public String getDescription() {
        return "Move a spawn to a slot of the spawn selector GUI";
    }

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(CC.t("&c/" + mainCommand + " " + getName() + " " + getArgs()));
            return;
        }
        final SpawnManager spawnManager = plugin.getSM().getSpawnManager();
        if (!spawnManager.getSpawns().containsKey(args[1].toLowerCase())) {
            sender.sendMessage(CC.t("&cThat spawn does not exist!"));
            return;
        }
        final int slot;
        try {
            slot = Integer.parseInt(args[2]);
        } catch (NumberFormatException ex) {
            sender.sendMessage(CC.t("&cThe slot must be a number."));
            return;
        }
        final int max = spawnManager.getMenuConfig().getSize() - 1;
        if (!spawnManager.getMenuConfig().setSlot(spawnManager.getSpawns().get(args[1].toLowerCase()).getName(), slot)) {
            sender.sendMessage(CC.t("&cThe slot must be between 0 and " + max + "."));
            return;
        }
        if (plugin.getSM().getGuiManager() != null)
            plugin.getSM().getGuiManager().refreshSpawnMenus();
        sender.sendMessage(CC.t("&aSpawn &e" + args[1] + " &amoved to slot &e" + slot + "&a."));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 2)
            return plugin.getSM().getSpawnManager().getSpawns().keySet()
                    .stream()
                    .filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase()))
                    .toList();
        if (args.length == 3)
            return Collections.singletonList("<slot 0-" + (plugin.getSM().getSpawnManager().getMenuConfig().getSize() - 1) + ">");
        return Collections.emptyList();
    }

}
