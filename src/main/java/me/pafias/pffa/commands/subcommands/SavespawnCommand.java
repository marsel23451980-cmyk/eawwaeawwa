package me.pafias.pffa.commands.subcommands;

import me.pafias.pffa.commands.BaseFFACommand;
import me.pafias.pffa.services.SpawnManager;
import me.pafias.putils.CC;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.util.Collections;
import java.util.List;

public class SavespawnCommand extends BaseFFACommand {

    public SavespawnCommand() {
        super("savespawn", "ffa.savespawn", "spawnsave", "addspawn", "spawnadd");
    }

    @NotNull
    @Override
    public String getArgs() {
        return "<name> [permission]";
    }

    @NotNull
    @Override
    public String getDescription() {
        return "Save a spawnpoint";
    }

    @Override
    public void execute(String mainCommand, CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(CC.t("&cOnly players."));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(CC.t("&c/" + mainCommand + " " + getName() + " " + getArgs()));
            return;
        }
        if (player.getInventory().getItemInMainHand().getType().equals(Material.AIR)) {
            sender.sendMessage(CC.t("&cYou have to have an item in your hand (will be the gui item)"));
            return;
        }
        final String name = args[1];
        if (name.contains("/") || name.contains("\\") || name.contains(".")) {
            sender.sendMessage(CC.t("&cThe spawn name cannot contain dots or slashes."));
            return;
        }
        final String permission = args.length >= 3 ? args[2] : null;
        final SpawnManager spawnManager = plugin.getSM().getSpawnManager();
        try {
            if (!spawnManager.saveNewSpawn(player, name, permission)) {
                sender.sendMessage(CC.t("&cA spawn with that name already exists (use /" + mainCommand + " deletespawn " + name + " first)."));
                return;
            }
        } catch (IOException e) {
            me.pafias.pffa.pFFA.get().getLogger().log(java.util.logging.Level.SEVERE, "Unexpected error", e);
            sender.sendMessage(CC.t("&cFailed to save spawn."));
            return;
        }
        if (plugin.getSM().getGuiManager() != null)
            plugin.getSM().getGuiManager().refreshSpawnMenus();
        sender.sendMessage(CC.t("&aSpawn saved. Slot & look can be changed in spawn_menu.yml or with /" + mainCommand + " spawnslot."));
    }

    @Override
    public List<String> tabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length >= 3) return Collections.emptyList();
        return Collections.singletonList("<spawn name>");
    }

}
